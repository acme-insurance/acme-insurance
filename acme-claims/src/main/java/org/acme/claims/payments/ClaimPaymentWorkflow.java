package org.acme.claims.payments;

import cloud.openworkflow.sdk.api.types.Workflow;
import cloud.openworkflow.sdk.impl.WorkflowInstance;
import io.cloudevents.CloudEvent;
import io.cloudevents.core.builder.CloudEventBuilder;
import io.quarkiverse.flow.Flow;
import io.quarkus.virtual.threads.VirtualThreads;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.ClaimStatus;
import org.acme.identity.CurrentActor;
import org.jboss.logging.Logger;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static io.quarkiverse.flow.dsl.FlowDSL.consumed;
import static io.quarkiverse.flow.dsl.FlowDSL.function;
import static io.quarkiverse.flow.dsl.FlowDSL.listen;
import static io.quarkiverse.flow.dsl.FlowDSL.withContext;
import static io.quarkiverse.flow.dsl.FlowDSL.toOne;
import static io.quarkiverse.flow.dsl.FlowWorkflowBuilder.workflow;

/**
 * The payment of an approved claim (ADR 0010): ask the bank to pay, then record its answer on the claim. When the bank
 * rejects the payment, the instance waits for an {@link IbanCorrected} event of its claim. When the claim was reopened
 * ({@code APPROVED} again), the instance pays again and records the answer. The steps are written by developers, no model chooses them. The state of the workflow is persisted
 * with the JPA provider of Quarkus Flow in the database of Claims, so a waiting instance survives a restart.
 */
@ApplicationScoped
public class ClaimPaymentWorkflow extends Flow {

    private static final Logger LOG = Logger.getLogger(ClaimPaymentWorkflow.class);

    static final String IBAN_CORRECTED_TYPE = "org.acme.claims.iban-corrected";
    private static final String PROBE_IBAN = "probe";
    private static final URI EVENT_SOURCE = URI.create("urn:acme:claims:payments");

    /**
     * An instance in progress. {@code settled} completes when the instance ends, fails or starts to wait for the
     * correction, whichever comes first. {@code listening} is set once the listener of the correction is registered.
     * {@code ended} is set when the workflow of the instance ends or fails.
     */
    record Run(UUID id, UUID claimId, WorkflowInstance instance, CompletableFuture<Void> settled, AtomicBoolean waiting,
            AtomicReference<Thread> thread, AtomicBoolean listening, AtomicBoolean ended) {
    }

    /**
     * The result of recording the bank's answer.
     */
    public record PaymentAnswer(ClaimPaymentRequest request, boolean rejected) {
    }

    private final PaymentService payments;
    private final ClaimPaymentRecorder recorder;
    private final ObjectMapper mapper;
    private final PaymentWorkflowConfig config;
    private final ExecutorService executor;
    private final CurrentActor actor;
    private final ConcurrentMap<UUID, Run> runs = new ConcurrentHashMap<>();
    /**
     * The runs by workflow instance id, kept in step with {@code runs}, so the listener filter finds a run without a
     * scan.
     */
    private final ConcurrentMap<String, Run> runsByInstanceId = new ConcurrentHashMap<>();
    /**
     * The timed-out instances, by instance id, until their workflow ends. The steps look here, so a step that runs on any
     * thread sees the cancellation.
     */
    private final ConcurrentMap<UUID, Run> cancelledRuns = new ConcurrentHashMap<>();

    public ClaimPaymentWorkflow(PaymentService payments, ClaimPaymentRecorder recorder, ObjectMapper mapper,
            PaymentWorkflowConfig config, @VirtualThreads ExecutorService executor, CurrentActor actor) {
        this.payments = payments;
        this.recorder = recorder;
        this.mapper = mapper;
        this.config = config;
        this.executor = executor;
        this.actor = actor;
    }

    /**
     * Starts the workflow for one claim and returns when the instance ends or, for a rejected payment, when it
     * listens for a corrected IBAN, so a rejected payment does not hold the caller. Does nothing when an instance
     * already runs for the claim. A failure of a step is thrown as it was raised by the step. When the instance does
     * neither within {@code acme.claims.payments.settle-timeout}, the claim is forgotten and an
     * {@link IllegalStateException} is thrown. When the instance is rejected but its listener does not register within
     * {@code acme.claims.payments.listener-timeout}, the run is cancelled and an {@link IllegalStateException} is
     * thrown too.
     *
     * @param request the claim to pay
     */
    public void run(ClaimPaymentRequest request) {
        CompletableFuture<Void> settled = new CompletableFuture<>();
        UUID runId = UUID.randomUUID();
        Run run = new Run(runId, request.claimId(), instance(request.withRunId(runId)), settled, new AtomicBoolean(),
                new AtomicReference<>(), new AtomicBoolean(), new AtomicBoolean());
        if (runs.putIfAbsent(request.claimId(), run) != null) {
            return;
        }
        runsByInstanceId.put(run.instance().id(), run);
        // start() runs the first steps on the calling thread: start on another one, so the wait below has a limit.
        executor.execute(() -> {
            run.thread().set(Thread.currentThread());
            try {
                run.instance().start().whenComplete((model, failure) -> {
                    end(run);
                    if (failure == null) {
                        settled.complete(null);
                    } else {
                        settled.completeExceptionally(failure);
                    }
                });
            } catch (RuntimeException e) {
                end(run);
                settled.completeExceptionally(e);
            }
        });
        try {
            settled.get(config.settleTimeout().toMillis(), TimeUnit.MILLISECONDS);
            if (run.waiting().get()) {
                awaitListening(request.claimId(), run);
            }
        } catch (TimeoutException e) {
            cancel(request.claimId(), run);
            throw new IllegalStateException("Payment workflow of claim " + request.claimId() + " did not settle within "
                    + config.settleTimeout(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while paying claim " + request.claimId(), e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() instanceof CompletionException c && c.getCause() != null ? c.getCause()
                    : e.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("Payment workflow failed for claim " + request.claimId(), cause);
        }
    }

    /**
     * Stops a timed-out instance: its thread is interrupted, and the steps that start after a step returns do nothing.
     */
    void cancel(UUID claimId, Run run) {
        cancelledRuns.put(run.id(), run);
        removeRun(claimId, run);
        if (run.ended().get()) {
            // The workflow ended before this call: nothing removes the entry later, and nothing is left to stop.
            cancelledRuns.remove(run.id());
            return;
        }
        Thread thread = run.thread().get();
        if (thread != null) {
            thread.interrupt();
        }
    }

    /**
     * Throws when the instance that runs the step timed out, whatever thread runs the step. A later instance of the
     * same claim is not affected.
     *
     * @param request the request of the instance that runs the step
     */
    private void checkNotCancelled(ClaimPaymentRequest request) {
        if (request.runId() != null && cancelledRuns.containsKey(request.runId())) {
            throw new CancellationException("The payment workflow instance timed out");
        }
    }

    /**
     * Finds the ids of the timed-out instances of a claim that have not ended yet.
     *
     * @param claimId the claim to pay
     * @return the instance ids, empty when none is cancelled
     */
    Set<UUID> cancelledRunIds(UUID claimId) {
        return cancelledRuns.values().stream().filter(run -> run.claimId().equals(claimId)).map(Run::id)
                .collect(Collectors.toSet());
    }

    /**
     * Finds the instance in progress for a claim.
     *
     * @param claimId the claim to pay
     * @return the run, empty when none is registered
     */
    Optional<Run> runOf(UUID claimId) {
        return Optional.ofNullable(runs.get(claimId));
    }

    /**
     * Tells whether an instance is in progress for a claim.
     *
     * @param claimId the claim to pay
     * @return true when an instance is registered for the claim
     */
    boolean isRunning(UUID claimId) {
        return runs.containsKey(claimId);
    }

    /**
     * Finds the instance of a claim that waits for a corrected IBAN.
     *
     * @param claimId the claim to pay
     * @return the instance, empty when none waits for the claim
     */
    public Optional<WorkflowInstance> waitingInstance(UUID claimId) {
        return Optional.ofNullable(runs.get(claimId)).filter(run -> run.waiting().get()).map(Run::instance);
    }

    /**
     * Tells whether the instance of a claim listens for a corrected IBAN.
     *
     * @param claimId the claim to pay
     * @return true when an instance of the claim has registered its listener
     */
    boolean listening(UUID claimId) {
        Run run = runs.get(claimId);
        return run != null && run.listening().get();
    }

    /**
     * Marks the instance as ended and forgets it, also when it was cancelled.
     */
    private void end(Run run) {
        run.ended().set(true);
        removeRun(run.claimId(), run);
        cancelledRuns.remove(run.id());
    }

    private void removeRun(UUID claimId, Run run) {
        runs.remove(claimId, run);
        runsByInstanceId.remove(run.instance().id(), run);
    }

    /**
     * Returns once the listener of the instance is registered. The workflow engine gives no signal for it, so this
     * sends probe events of a claim that does not exist: the filter of the listener sees them, and marks the instance
     * as listening, only when the listener is registered. On timeout, the run is cancelled and forgotten.
     */
    private void awaitListening(UUID claimId, Run run) {
        Instant deadline = Instant.now().plus(config.listenerTimeout());
        while (!run.listening().get()) {
            if (Instant.now().isAfter(deadline)) {
                cancel(claimId, run);
                throw new IllegalStateException("The payment workflow does not listen for a corrected IBAN");
            }
            publish(new IbanCorrected(UUID.randomUUID(), PROBE_IBAN));
            if (!run.listening().get()) {
                try {
                    Thread.sleep(config.probeInterval());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted while waiting for the listener", e);
                }
            }
        }
    }

    /**
     * Hands a correction to the instance that waits for it, after the instance registered its listener, and logs a debug line with the claim id when none waits.
     *
     * @param event the corrected IBAN of a claim
     */
    void deliver(IbanCorrected event) {
        Run run = runs.get(event.claimId());
        if (run != null && run.waiting().get() && !run.listening().get()) {
            // The claim is already PAYMENT_REJECTED while the listener registers: wait for it, or the event is lost.
            awaitListening(event.claimId(), run);
        }
        if (waitingInstance(event.claimId()).isEmpty()) {
            LOG.debugf("No instance waits for the corrected IBAN of claim %s", event.claimId());
        }
        publish(event);
    }

    private void publish(IbanCorrected event) {
        // The IBAN stays out of the workflow event: the engine logs and persists event data, and the bank does not
        // check the IBAN.
        IbanCorrected withoutIban = new IbanCorrected(event.claimId(), null);
        CloudEvent cloudEvent = CloudEventBuilder.v1().withId(UUID.randomUUID().toString())
                .withType(IBAN_CORRECTED_TYPE).withSource(EVENT_SOURCE)
                .withData("application/json", mapper.writeValueAsBytes(withoutIban)).build();
        definition().application().eventPublishers().forEach(publisher -> publisher.publish(cloudEvent));
    }

    @Override
    public Workflow descriptor() {
        return workflow("claim-payment")
                .tasks(
                        function("pay", this::pay, ClaimPaymentRequest.class),
                        function("record-answer", this::recordAnswer, ClaimPaymentRequest.class),
                        function("mark-waiting", this::markWaiting, PaymentAnswer.class)
                                .when(PaymentAnswer::rejected, PaymentAnswer.class),
                        listen("wait-for-correction",
                                toOne(consumed(IBAN_CORRECTED_TYPE).dataAs(IbanCorrected.class, this::isForInstance)))
                                .when(PaymentAnswer::rejected, PaymentAnswer.class),
                        withContext("pay-again", this::payAgain, Object.class, ClaimPaymentRequest.class),
                        function("record-again", this::recordAgain, ClaimPaymentRequest.class))
                .build();
    }

    private ClaimPaymentRequest pay(ClaimPaymentRequest request) {
        // With the JPA provider the steps do not run on the thread that started the instance: a timeout must
        // interrupt the thread that holds the payment.
        Run run = runs.get(request.claimId());
        if (run != null && run.id().equals(request.runId())) {
            run.thread().set(Thread.currentThread());
        }
        payments.pay(request.outboxId(), request.claimId(), request.policyNumber(), request.amount(),
                request.currency());
        return request;
    }

    PaymentAnswer recordAnswer(ClaimPaymentRequest request) {
        checkNotCancelled(request);
        boolean rejected = actor.runFor(request.onBehalfOf(), () -> recorder.record(request.claimId()))
                .filter(ClaimStatus.PAYMENT_REJECTED::equals).isPresent();
        return new PaymentAnswer(request, rejected);
    }

    /**
     * Pays again after a correction, when the claim was reopened. After a first payment that the bank accepted, or a
     * correction signal that no request reopened, the claim is not {@code APPROVED} and nothing is paid. The request
     * is read from the input of the instance, because the step follows the wait.
     */
    private ClaimPaymentRequest payAgain(Object ignored, cloud.openworkflow.sdk.impl.WorkflowContextData workflow) {
        ClaimPaymentRequest request = workflow.instanceData().input().as(ClaimPaymentRequest.class).orElseThrow();
        checkNotCancelled(request);
        if (recorder.isApproved(request.claimId())) {
            payments.pay(request.outboxId() + ":again", request.claimId(), request.policyNumber(), request.amount(),
                    request.currency());
        }
        return request;
    }

    private ClaimPaymentRequest recordAgain(ClaimPaymentRequest request) {
        checkNotCancelled(request);
        actor.runFor(request.onBehalfOf(), () -> recorder.record(request.claimId()));
        return request;
    }

    PaymentAnswer markWaiting(PaymentAnswer answer) {
        checkNotCancelled(answer.request());
        Run run = runs.get(answer.request().claimId());
        if (run != null) {
            run.waiting().set(true);
            run.settled().complete(null);
        }
        return answer;
    }

    /**
     * Tells whether a correction is for the claim stored in the input of an instance, so an instance restored after a
     * restart is matched too.
     *
     * @param event the corrected IBAN of a claim
     * @param workflow the instance that listens
     * @return true when the input of the instance holds the claim of the event
     */
    boolean isForClaim(IbanCorrected event, cloud.openworkflow.sdk.impl.WorkflowContextData workflow) {
        return Optional.ofNullable(workflow.instanceData().input())
                .flatMap(input -> input.as(ClaimPaymentRequest.class))
                .map(request -> request.claimId().equals(event.claimId()))
                .orElse(false);
    }

    /**
     * Marks the run of the instance of a workflow context as listening. Does nothing when no run has that instance.
     *
     * @param workflow the context of the instance that listens
     */
    void markListening(cloud.openworkflow.sdk.impl.WorkflowContextData workflow) {
        Run run = runsByInstanceId.get(workflow.instanceData().id());
        if (run != null) {
            run.listening().set(true);
        }
    }

    private boolean isForInstance(IbanCorrected event, cloud.openworkflow.sdk.impl.WorkflowContextData workflow,
            cloud.openworkflow.sdk.impl.TaskContextData task) {
        // The filter runs only for a registered listener: it tells that the instance listens.
        markListening(workflow);
        return isForClaim(event, workflow);
    }
}
