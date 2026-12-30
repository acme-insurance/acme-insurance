package org.acme.claims.payments;

import io.quarkus.signals.Signal;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

/**
 * When the payment workflow returns for a rejected payment, the instance already listens for the corrected IBAN.
 */
@QuarkusTest
@TestProfile(InvalidIbanProfile.class)
class ClaimPaymentListenerReadyTest {

    @Inject
    ClaimPaymentWorkflow workflow;

    @Inject
    Signal<IbanCorrected> ibanCorrected;

    @Inject
    ListenerRegistrationDelay registrationDelay;

    @AfterEach
    void noDelay() {
        registrationDelay.delayBy(Duration.ZERO);
    }

    private static ClaimPaymentRequest request(UUID claimId) {
        return new ClaimPaymentRequest(UUID.randomUUID().toString(), claimId, "CAR-2024-0042",
                new BigDecimal("4800.00"), "EUR");
    }

    @Test
    void ac1ARejectedPaymentLeavesTheInstanceListeningWhenRunReturns() {
        for (int i = 0; i < 10; i++) {
            UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();

            workflow.run(request(claimId));

            assertThat(workflow.listening(claimId)).as("listening right after run, claim %d", i).isTrue();
        }
    }

    @Test
    void ac2ACorrectionRightAfterRunEndsTheInstanceAndKeepsTheClaimRejected() {
        registrationDelay.delayBy(Duration.ofMillis(300));
        for (int i = 0; i < 3; i++) {
            UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
            workflow.run(request(claimId));

            ibanCorrected.publish(new IbanCorrected(claimId, "DE89370400440532013000"));

            await().atMost(Duration.ofSeconds(10)).untilAsserted(
                    () -> assertThat(workflow.waitingInstance(claimId)).isEmpty());
            assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.PAYMENT_REJECTED);
        }
    }

    @Test
    void aRunThatTimesOutWaitingForTheListenerIsForgotten() {
        // Longer than the listener timeout of the profile, 1 s.
        registrationDelay.delayBy(Duration.ofSeconds(3));
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();

        assertThatThrownBy(() -> workflow.run(request(claimId))).isInstanceOf(IllegalStateException.class);

        assertThat(workflow.isRunning(claimId)).isFalse();
    }
}
