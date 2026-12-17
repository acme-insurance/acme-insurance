package org.acme.claims.payments;

import cloud.openworkflow.sdk.api.types.Workflow;
import cloud.openworkflow.sdk.impl.WorkflowInstance;
import io.cloudevents.CloudEvent;
import io.cloudevents.core.builder.CloudEventBuilder;
import io.quarkiverse.flow.Flow;
import io.quarkus.virtual.threads.VirtualThreads;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.ClaimStatus;
import org.jboss.logging.Logger;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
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

import static io.quarkiverse.flow.dsl.FlowDSL.consumed;
import static io.quarkiverse.flow.dsl.FlowDSL.function;
import static io.quarkiverse.flow.dsl.FlowDSL.listen;
import static io.quarkiverse.flow.dsl.FlowDSL.toOne;
import static io.quarkiverse.flow.dsl.FlowWorkflowBuilder.workflow;

/**
 * The payment of an approved claim (ADR 0010): ask the bank to pay, then record its answer on the claim. When the bank
 * rejects the payment, the instance waits for an {@link IbanCorrected} event of its claim and then ends; paying again
 * is a later step. The steps are written by developers, no model chooses them. The state of the workflow is not
 * persisted yet.
 */
@ApplicationScoped
public class ClaimPaymentWorkflow extends Flow {

    private static final Logger LOG = Logger.getLogger(ClaimPaymentWorkflow.class);

    static final String IBAN_CORRECTED_TYPE = "org.acme.claims.iban-corrected";
    private static final URI EVENT_SOURCE = URI.create("urn:acme:claims:payments");

    /**
     * An instance in progress. {@code settled} completes when the instance ends, fails or starts to wait for the
     * correction, whichever comes first.
     */
    private record Run(UUID id, WorkflowInstance instance, CompletableFuture<Void> settled, AtomicBoolean waiting,
            AtomicBoolean cancelled, AtomicReference<Thread> thread) {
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
    private final ConcurrentMap<UUID, Run> runs = new ConcurrentHashMap<>();
    /**
     * The ids of the timed-out instances of each claim, until their workflow ends. The steps look here, so a step that
     * runs on any thread sees the cancellation, and a later timeout of the same claim does not hide an earlier one.
     */
    private final ConcurrentMap<UUID, Set<UUID>> cancelledRuns = new ConcurrentHashMap<>();

    public ClaimPaymentWorkflow(PaymentService payments, ClaimPaymentRecorder recorder, ObjectMapper mapper,
            PaymentWorkflowConfig config, @VirtualThreads ExecutorService executor) {
        this.payments = payments;
        this.recorder = recorder;
        this.mapper = mapper;
        this.config = config;
        this.executor = executor;
    }

    /**
     * Starts the workflow for one claim and returns when the instance ends or starts to wait for a corrected IBAN, so
     * a rejected payment does not hold the caller. Does nothing when an instance already runs for the claim. A
     * failure of a step is thrown as it was raised by the step. When the instance does neither within
     * {@code acme.claims.payments.settle-timeout}, the claim is forgotten and an {@link IllegalStateException} is thrown.
     *
     * @param request the claim to pay
     */
    public void run(ClaimPaymentRequest request) {
        CompletableFuture<Void> settled = new CompletableFuture<>();
        UUID runId = UUID.randomUUID();
        Run run = new Run(runId, instance(request.withRunId(runId)), settled, new AtomicBoolean(),
                new AtomicBoolean(), new AtomicReference<>());
        if (runs.putIfAbsent(request.claimId(), run) != null) {
            return;
        }
        // start() runs the first steps on the calling thread: start on another one, so the wait below has a limit.
        executor.execute(() -> {
            run.thread().set(Thread.currentThread());
            try {
                run.instance().start().whenComplete((model, failure) -> {
                    forget(request.claimId(), run);
                    if (failure == null) {
                        settled.complete(null);
                    } else {
                        settled.completeExceptionally(failure);
                    }
                });
            } catch (RuntimeException e) {
                forget(request.claimId(), run);
                settled.completeExceptionally(e);
            }
        });
        try {
            settled.get(config.settleTimeout().toMillis(), TimeUnit.MILLISECONDS);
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
    private void cancel(UUID claimId, Run run) {
        run.cancelled().set(true);
        cancelledRuns.computeIfAbsent(claimId, id -> ConcurrentHashMap.newKeySet()).add(run.id());
        runs.remove(claimId, run);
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
        if (request.runId() != null
                && cancelledRuns.getOrDefault(request.claimId(), Set.of()).contains(request.runId())) {
            throw new CancellationException("The payment workflow instance timed out");
        }
    }

    /**
     * Finds the ids of the timed-out instances of a claim that have not ended yet. The tests use it to build a
     * request that belongs to a cancelled instance.
     *
     * @param claimId the claim to pay
     * @return the instance ids, empty when none is cancelled
     */
    Set<UUID> cancelledRunIds(UUID claimId) {
        return Set.copyOf(cancelledRuns.getOrDefault(claimId, Set.of()));
    }

    /**
     * Drops the cancellation of an instance whose workflow ended.
     */
    private void forget(UUID claimId, Run run) {
        runs.remove(claimId, run);
        cancelledRuns.computeIfPresent(claimId, (id, ids) -> {
            ids.remove(run.id());
            return ids.isEmpty() ? null : ids;
        });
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
     * Hands a correction to the instance that waits for it, and logs a debug line with the claim id when none waits.
     *
     * @param event the corrected IBAN of a claim
     */
    void deliver(IbanCorrected event) {
        if (waitingInstance(event.claimId()).isEmpty()) {
            LOG.debugf("No instance waits for the corrected IBAN of claim %s", event.claimId());
        }
        CloudEvent cloudEvent = CloudEventBuilder.v1().withId(UUID.randomUUID().toString())
                .withType(IBAN_CORRECTED_TYPE).withSource(EVENT_SOURCE)
                .withData("application/json", mapper.writeValueAsBytes(event)).build();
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
                                .when(PaymentAnswer::rejected, PaymentAnswer.class))
                .build();
    }

    private ClaimPaymentRequest pay(ClaimPaymentRequest request) {
        payments.pay(request.outboxId(), request.claimId(), request.policyNumber(), request.amount(),
                request.currency());
        return request;
    }

    PaymentAnswer recordAnswer(ClaimPaymentRequest request) {
        checkNotCancelled(request);
        boolean rejected = recorder.record(request.claimId()).filter(ClaimStatus.PAYMENT_REJECTED::equals).isPresent();
        return new PaymentAnswer(request, rejected);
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

    private boolean isForInstance(IbanCorrected event, cloud.openworkflow.sdk.impl.WorkflowContextData workflow,
            cloud.openworkflow.sdk.impl.TaskContextData task) {
        Run run = runs.get(event.claimId());
        return run != null && run.instance().id().equals(workflow.instanceData().id());
    }
}
