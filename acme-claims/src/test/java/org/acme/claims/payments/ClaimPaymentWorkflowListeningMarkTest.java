package org.acme.claims.payments;

import cloud.openworkflow.sdk.impl.WorkflowContextData;
import cloud.openworkflow.sdk.impl.WorkflowDefinitionData;
import cloud.openworkflow.sdk.impl.WorkflowInstanceData;
import cloud.openworkflow.sdk.impl.WorkflowModel;
import cloud.openworkflow.sdk.impl.WorkflowStatus;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.awaitility.Awaitility.await;

/**
 * The listener filter marks the run of the instance in its context, and no other run.
 */
@QuarkusTest
@TestProfile(InvalidIbanProfile.class)
class ClaimPaymentWorkflowListeningMarkTest {

    @Inject
    ClaimPaymentWorkflow workflow;

    private UUID rejectedRun() {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        workflow.run(new ClaimPaymentRequest(UUID.randomUUID().toString(), claimId, "CAR-2024-0042",
                new BigDecimal("4800.00"), "EUR"));
        return claimId;
    }

    /**
     * Waits until the run of the claim has marked itself listening, then clears the mark, so the run cannot set it
     * again after the reset.
     */
    private void resetOnceListening(UUID claimId) {
        await().until(() -> workflow.listening(claimId));
        workflow.resetListening(claimId);
    }

    @Test
    void ac1OnlyTheRunOfTheContextIsMarkedListening() {
        List<UUID> claims = List.of(rejectedRun(), rejectedRun(), rejectedRun());
        String instanceId = workflow.waitingInstance(claims.get(1)).orElseThrow().id();
        claims.forEach(this::resetOnceListening);

        workflow.markListening(contextOf(instanceId));

        assertThat(workflow.listening(claims.get(0))).isFalse();
        assertThat(workflow.listening(claims.get(1))).isTrue();
        assertThat(workflow.listening(claims.get(2))).isFalse();
    }

    @Test
    void ac2AnEndedRunIsNotMarkedAndNothingIsThrown() {
        UUID other = rejectedRun();
        resetOnceListening(other);
        // An instance without a run, as one restored after a restart.
        String unknownInstanceId = UUID.randomUUID().toString();

        assertThatCode(() -> workflow.markListening(contextOf(unknownInstanceId))).doesNotThrowAnyException();

        assertThat(workflow.listening(other)).isFalse();
    }

    private static WorkflowContextData contextOf(String instanceId) {
        WorkflowInstanceData instance = new WorkflowInstanceData() {
            @Override
            public String id() {
                return instanceId;
            }

            @Override
            public Instant startedAt() {
                return Instant.EPOCH;
            }

            @Override
            public Instant completedAt() {
                return null;
            }

            @Override
            public WorkflowModel input() {
                return null;
            }

            @Override
            public WorkflowStatus status() {
                return null;
            }

            @Override
            public WorkflowModel context() {
                return null;
            }
        };
        return new WorkflowContextData() {
            @Override
            public WorkflowInstanceData instanceData() {
                return instance;
            }

            @Override
            public WorkflowModel context() {
                return null;
            }

            @Override
            public WorkflowDefinitionData definition() {
                return null;
            }
        };
    }
}
