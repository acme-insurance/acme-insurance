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
@TestProfile(SwitchablePaymentProfile.class)
class ClaimPaymentWorkflowCancelTest {

    @Inject
    ClaimPaymentWorkflow workflow;

    @BeforeEach
    void reset() {
        SwitchablePaymentService.reset();
        SwitchablePaymentService.mode = SwitchablePaymentService.Mode.HOLD;
    }

    @AfterAll
    static void releaseHeldPayments() {
        // A payment left waiting keeps its thread alive and delays the application's shutdown by 60 s.
        SwitchablePaymentService.reset();
    }

    private static ClaimPaymentRequest request(UUID claimId) {
        return new ClaimPaymentRequest(UUID.randomUUID().toString(), claimId, "CAR-2024-0042",
                new BigDecimal("4800.00"), "EUR");
    }

    @Test
    void ac1TheThreadOfATimedOutInstanceIsInterrupted() throws InterruptedException {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();

        assertThatThrownBy(() -> workflow.run(request(claimId))).isInstanceOf(IllegalStateException.class);

        assertThat(SwitchablePaymentService.interrupted.await(10, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void ac2AStepThatReturnsAfterTheTimeoutIsTheLastOne() throws InterruptedException {
        SwitchablePaymentService.ignoreInterrupt = true;
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();

        assertThatThrownBy(() -> workflow.run(request(claimId))).isInstanceOf(IllegalStateException.class);
        assertThat(SwitchablePaymentService.interrupted.await(10, TimeUnit.SECONDS)).isTrue();
        SwitchablePaymentService.release.countDown();

        // The JPA provider runs the steps on a pooled thread that stays alive: wait for the step to return and the
        // instance to end instead.
        assertThat(SwitchablePaymentService.returned.await(10, TimeUnit.SECONDS)).isTrue();
        await().atMost(Duration.ofSeconds(10)).until(() -> workflow.cancelledRunId(claimId).isEmpty());
        assertThat(SwitchablePaymentService.lookups).hasValue(0);
        assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.APPROVED);
        assertThat(workflow.isRunning(claimId)).isFalse();
    }

    @Test
    void ac3AnInstanceThatSettlesIsNotInterrupted() {
        SwitchablePaymentService.recordPayment = true;
        SwitchablePaymentService.release.countDown();
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();

        workflow.run(request(claimId));

        assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.PAID);
        assertThat(SwitchablePaymentService.thread.isInterrupted()).isFalse();
        assertThat(SwitchablePaymentService.interrupted.getCount()).isEqualTo(1);
    }
}
