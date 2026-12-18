package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

/**
 * A payment workflow instance that times out is cancelled.
 */
@QuarkusTest
@TestProfile(StuckPaymentProfile.class)
class ClaimPaymentWorkflowCancelTest {

    @Inject
    ClaimPaymentWorkflow workflow;

    @BeforeEach
    void reset() {
        StuckPaymentService.reset();
    }

    @AfterAll
    static void releaseHeldPayments() {
        // A payment left waiting keeps its thread alive and delays the application's shutdown by 60 s.
        StuckPaymentService.reset();
    }

    private static ClaimPaymentRequest request(UUID claimId) {
        return new ClaimPaymentRequest(UUID.randomUUID().toString(), claimId, "CAR-2024-0042",
                new BigDecimal("4800.00"), "EUR");
    }

    @Test
    void ac1TheThreadOfATimedOutInstanceIsInterrupted() throws InterruptedException {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();

        assertThatThrownBy(() -> workflow.run(request(claimId))).isInstanceOf(IllegalStateException.class);

        assertThat(StuckPaymentService.interrupted.await(10, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void ac2AStepThatReturnsAfterTheTimeoutIsTheLastOne() throws InterruptedException {
        StuckPaymentService.ignoreInterrupt = true;
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();

        assertThatThrownBy(() -> workflow.run(request(claimId))).isInstanceOf(IllegalStateException.class);
        assertThat(StuckPaymentService.interrupted.await(10, TimeUnit.SECONDS)).isTrue();
        StuckPaymentService.release.countDown();

        // The JPA provider runs the steps on a pooled thread that stays alive: wait for the step to return and the
        // instance to end instead.
        assertThat(StuckPaymentService.returned.await(10, TimeUnit.SECONDS)).isTrue();
        await().atMost(Duration.ofSeconds(10)).until(() -> workflow.cancelledRunId(claimId).isEmpty());
        assertThat(StuckPaymentService.lookups).hasValue(0);
        assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.APPROVED);
        assertThat(workflow.isRunning(claimId)).isFalse();
    }

    @Test
    void ac3AnInstanceThatSettlesIsNotInterrupted() {
        StuckPaymentService.recordPayment = true;
        StuckPaymentService.release.countDown();
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();

        workflow.run(request(claimId));

        assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.PAID);
        assertThat(StuckPaymentService.thread.isInterrupted()).isFalse();
        assertThat(StuckPaymentService.interrupted.getCount()).isEqualTo(1);
    }
}
