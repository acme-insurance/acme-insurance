package org.acme.claims.payments;

import cloud.openworkflow.sdk.api.types.Workflow;
import io.quarkiverse.flow.Flow;
import jakarta.enterprise.context.ApplicationScoped;

import cloud.openworkflow.sdk.impl.WorkflowInstance;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;

import static io.quarkiverse.flow.dsl.FlowDSL.function;
import static io.quarkiverse.flow.dsl.FlowWorkflowBuilder.workflow;

/**
 * The payment of an approved claim (ADR 0010): ask the bank to pay, then record its answer on the claim. The steps
 * are written by developers, no model chooses them. The state of the workflow is not persisted yet.
 */
@ApplicationScoped
public class ClaimPaymentWorkflow extends Flow {

    private final PaymentService payments;
    private final ClaimPaymentRecorder recorder;

    public ClaimPaymentWorkflow(PaymentService payments, ClaimPaymentRecorder recorder) {
        this.payments = payments;
        this.recorder = recorder;
    }

    /**
     * Runs the workflow for one claim and waits for its end. A failure of a step is thrown as it was raised by the
     * step.
     *
     * @param request the claim to pay
     */
    public void run(ClaimPaymentRequest request) {
        try {
            instance(request).start().toCompletableFuture().get();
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
        return Optional.empty();
    }

    @Override
    public Workflow descriptor() {
        return workflow("claim-payment")
                .tasks(
                        function("pay", this::pay, ClaimPaymentRequest.class),
                        function("record-answer", this::recordAnswer, ClaimPaymentRequest.class))
                .build();
    }

    private ClaimPaymentRequest pay(ClaimPaymentRequest request) {
        payments.pay(request.outboxId(), request.claimId(), request.policyNumber(), request.amount(),
                request.currency());
        return request;
    }

    private ClaimPaymentRequest recordAnswer(ClaimPaymentRequest request) {
        recorder.record(request.claimId());
        return request;
    }
}
