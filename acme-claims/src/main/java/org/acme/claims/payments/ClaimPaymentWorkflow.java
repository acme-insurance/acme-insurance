package org.acme.claims.payments;

import cloud.openworkflow.sdk.api.types.Workflow;
import cloud.openworkflow.sdk.impl.WorkflowInstance;
import io.cloudevents.CloudEvent;
import io.cloudevents.core.builder.CloudEventBuilder;
import io.quarkiverse.flow.Flow;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.ClaimStatus;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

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

    static final String IBAN_CORRECTED_TYPE = "org.acme.claims.iban-corrected";
    private static final String PROBE_IBAN = "probe";
    private static final Duration LISTENER_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration PROBE_INTERVAL = Duration.ofMillis(5);
    private static final URI EVENT_SOURCE = URI.create("urn:acme:claims:payments");

    /**
     * An instance in progress. {@code settled} completes when the instance ends, fails or starts to wait for the
     * correction, whichever comes first. {@code listening} is set once the listener of the correction is registered.
     */
    private record Run(WorkflowInstance instance, CompletableFuture<Void> settled, AtomicBoolean waiting,
            AtomicBoolean listening) {
    }

    /**
     * The result of recording the bank's answer.
     */
    public record PaymentAnswer(ClaimPaymentRequest request, boolean rejected) {
    }

    private final PaymentService payments;
    private final ClaimPaymentRecorder recorder;
    private final ObjectMapper mapper;
    private final ConcurrentMap<UUID, Run> runs = new ConcurrentHashMap<>();

    public ClaimPaymentWorkflow(PaymentService payments, ClaimPaymentRecorder recorder, ObjectMapper mapper) {
        this.payments = payments;
        this.recorder = recorder;
        this.mapper = mapper;
    }

    /**
     * Starts the workflow for one claim and returns when the instance ends or starts to wait for a corrected IBAN, so
     * a rejected payment does not hold the caller. Does nothing when an instance already runs for the claim. A
     * failure of a step is thrown as it was raised by the step.
     *
     * @param request the claim to pay
     */
    public void run(ClaimPaymentRequest request) {
        CompletableFuture<Void> settled = new CompletableFuture<>();
        Run run = new Run(instance(request), settled, new AtomicBoolean(), new AtomicBoolean());
        if (runs.putIfAbsent(request.claimId(), run) != null) {
            return;
        }
        run.instance().start().whenComplete((model, failure) -> {
            runs.remove(request.claimId(), run);
            if (failure == null) {
                settled.complete(null);
            } else {
                settled.completeExceptionally(failure);
            }
        });
        try {
            settled.get();
            if (run.waiting().get()) {
                awaitListening(run);
            }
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
     * Returns once the listener of the instance is registered. The workflow engine gives no signal for it, so this
     * sends probe events of a claim that does not exist: the filter of the listener sees them, and marks the instance
     * as listening, only when the listener is registered.
     */
    private void awaitListening(Run run) {
        Instant deadline = Instant.now().plus(LISTENER_TIMEOUT);
        while (!run.listening().get()) {
            if (Instant.now().isAfter(deadline)) {
                throw new IllegalStateException("The payment workflow does not listen for a corrected IBAN");
            }
            publish(new IbanCorrected(UUID.randomUUID(), PROBE_IBAN));
            if (!run.listening().get()) {
                try {
                    Thread.sleep(PROBE_INTERVAL);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted while waiting for the listener", e);
                }
            }
        }
    }

    /**
     * Hands a correction to the instance that waits for it.
     *
     * @param event the corrected IBAN of a claim
     */
    void deliver(IbanCorrected event) {
        publish(event);
    }

    private void publish(IbanCorrected event) {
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

    private PaymentAnswer recordAnswer(ClaimPaymentRequest request) {
        boolean rejected = recorder.record(request.claimId()).filter(ClaimStatus.PAYMENT_REJECTED::equals).isPresent();
        return new PaymentAnswer(request, rejected);
    }

    private PaymentAnswer markWaiting(PaymentAnswer answer) {
        Run run = runs.get(answer.request().claimId());
        if (run != null) {
            run.waiting().set(true);
            run.settled().complete(null);
        }
        return answer;
    }

    private boolean isForInstance(IbanCorrected event, cloud.openworkflow.sdk.impl.WorkflowContextData workflow,
            cloud.openworkflow.sdk.impl.TaskContextData task) {
        // The filter runs only for a registered listener: it tells that the instance listens.
        runs.values().stream().filter(candidate -> candidate.instance().id().equals(workflow.instanceData().id()))
                .forEach(candidate -> candidate.listening().set(true));
        Run run = runs.get(event.claimId());
        return run != null && run.instance().id().equals(workflow.instanceData().id());
    }
}
