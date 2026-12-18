package org.acme.claims.payments;

import cloud.openworkflow.sdk.impl.WorkflowContextData;
import cloud.openworkflow.sdk.impl.WorkflowDefinitionData;
import cloud.openworkflow.sdk.impl.WorkflowInstanceData;
import cloud.openworkflow.sdk.impl.WorkflowModel;
import cloud.openworkflow.sdk.impl.WorkflowStatus;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A correction is matched to a waiting instance by the claim id stored in the input of the instance, not by the
 * in-memory map of runs, which is empty after a restart.
 */
@QuarkusTest
class ClaimPaymentWorkflowClaimMatchTest {

    @Inject
    ClaimPaymentWorkflow workflow;

    @Test
    void ac1ARestoredInstanceMatchesTheCorrectionOfItsClaim() {
        UUID claimId = UUID.randomUUID();
        assertThat(workflow.isRunning(claimId)).as("no in-memory run, as after a restart").isFalse();

        assertThat(workflow.isForClaim(new IbanCorrected(claimId, "DE89370400440532013000"), restored(claimId)))
                .isTrue();
    }

    @Test
    void ac2OnlyTheInstanceOfTheCorrectedClaimMatches() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        IbanCorrected correction = new IbanCorrected(first, "DE89370400440532013000");

        assertThat(workflow.isForClaim(correction, restored(first))).isTrue();
        assertThat(workflow.isForClaim(correction, restored(second))).isFalse();
    }

    @Test
    void ac2AnInstanceWithoutAnInputMatchesNothing() {
        assertThat(workflow.isForClaim(new IbanCorrected(UUID.randomUUID(), "probe"), contextWithInput(null)))
                .isFalse();
    }

    private static WorkflowContextData restored(UUID claimId) {
        ClaimPaymentRequest request = new ClaimPaymentRequest("outbox-1", claimId, "CAR-2024-0042",
                new BigDecimal("4800.00"), "EUR", UUID.randomUUID());
        return contextWithInput(request);
    }

    private static WorkflowContextData contextWithInput(ClaimPaymentRequest request) {
        WorkflowModel input = new WorkflowModel() {
            @Override
            public <T> Optional<T> as(Class<T> type) {
                return type.isInstance(request) ? Optional.of(type.cast(request)) : Optional.empty();
            }

            @Override
            public Optional<Boolean> asBoolean() {
                return Optional.empty();
            }

            @Override
            public java.util.Collection<WorkflowModel> asCollection() {
                return java.util.List.of();
            }

            @Override
            public Optional<String> asText() {
                return Optional.empty();
            }

            @Override
            public Optional<java.time.OffsetDateTime> asDate() {
                return Optional.empty();
            }

            @Override
            public Optional<Number> asNumber() {
                return Optional.empty();
            }

            @Override
            public Optional<java.util.Map<String, Object>> asMap() {
                return Optional.empty();
            }

            @Override
            public Object asJavaObject() {
                return request;
            }

            @Override
            public Class<?> objectClass() {
                return ClaimPaymentRequest.class;
            }
        };
        WorkflowInstanceData instance = new WorkflowInstanceData() {
            @Override
            public String id() {
                return "restored-instance";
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
                return request == null ? null : input;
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
