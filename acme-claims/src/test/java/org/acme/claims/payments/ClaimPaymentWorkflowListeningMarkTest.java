package org.acme.claims.payments;

import cloud.openworkflow.sdk.impl.WorkflowContextData;
import cloud.openworkflow.sdk.impl.WorkflowDefinitionData;
import cloud.openworkflow.sdk.impl.WorkflowInstanceData;
import cloud.openworkflow.sdk.impl.WorkflowModel;
import cloud.openworkflow.sdk.impl.WorkflowStatus;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.virtual.threads.VirtualThreads;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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

    @Inject
    ListenerRegistrationDelay registrationDelay;

    @Inject
    @VirtualThreads
    ExecutorService executor;

    private final List<Future<?>> runs = new ArrayList<>();

    @AfterEach
    void releaseTheListeners() throws Exception {
        registrationDelay.release();
        for (Future<?> run : runs) {
            run.get(30, TimeUnit.SECONDS);
        }
    }

    /**
     * Starts a run whose listener is held back, and returns once the instance waits for the correction.
     */
    private UUID unmarkedRun() {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        runs.add(executor.submit(() -> workflow.run(new ClaimPaymentRequest(UUID.randomUUID().toString(), claimId,
                "CAR-2024-0042", new BigDecimal("4800.00"), "EUR"))));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(
                () -> assertThat(workflow.waitingInstance(claimId)).isPresent());
        return claimId;
    }

    @Test
    void ac1OnlyTheRunOfTheContextIsMarkedListening() {
        registrationDelay.hold();
        List<UUID> claims = List.of(unmarkedRun(), unmarkedRun(), unmarkedRun());
        String instanceId = workflow.waitingInstance(claims.get(1)).orElseThrow().id();

        workflow.markListening(contextOf(instanceId));

        assertThat(workflow.listening(claims.get(0))).isFalse();
        assertThat(workflow.listening(claims.get(1))).isTrue();
        assertThat(workflow.listening(claims.get(2))).isFalse();
    }

    @Test
    void ac2AnEndedRunIsNotMarkedAndNothingIsThrown() {
        registrationDelay.hold();
        UUID other = unmarkedRun();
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
