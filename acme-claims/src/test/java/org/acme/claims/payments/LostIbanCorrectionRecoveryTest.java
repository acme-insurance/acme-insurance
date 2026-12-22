package org.acme.claims.payments;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.PaymentStatus;
import org.acme.claims.ClaimEntity;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The recovery job wakes the payment workflow of a claim that was reopened after an IBAN correction whose signal was
 * lost.
 */
@QuarkusTest
@TestProfile(InvalidIbanProfile.class)
class LostIbanCorrectionRecoveryTest {

    @Inject
    LostIbanCorrectionRecovery recovery;

    @Inject
    PaymentService payments;

    @Inject
    SentCorrections sent;

    private static UUID rejectedClaim() {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(ClaimPaymentWorkflowTest.statusOf(claimId))
                .isEqualTo(ClaimStatus.PAYMENT_REJECTED));
        return claimId;
    }

    /**
     * Reopens the claim as the correction does, without sending the signal.
     */
    private static void reopenWithoutSignal(UUID claimId) {
        QuarkusTransaction.requiringNew().run(() -> ClaimEntity.update("status = ?1 where id = ?2",
                ClaimStatus.APPROVED, claimId));
    }

    @Test
    void ac1ALostSignalIsSentAndTheClaimIsPaidOnce() {
        UUID claimId = rejectedClaim();
        reopenWithoutSignal(claimId);

        recovery.recover();

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(ClaimPaymentWorkflowTest.statusOf(claimId))
                .isEqualTo(ClaimStatus.PAID));
        assertThat(payments.paymentsOf(claimId)).hasSize(1);
        assertThat(payments.paymentsOf(claimId).getFirst().status()).isEqualTo(PaymentStatus.PAID);
    }

    @Test
    void ac2RunningTwiceStillPaysOnce() {
        UUID claimId = rejectedClaim();
        reopenWithoutSignal(claimId);

        recovery.recover();
        recovery.recover();

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(ClaimPaymentWorkflowTest.statusOf(claimId))
                .isEqualTo(ClaimStatus.PAID));
        assertThat(payments.paymentsOf(claimId)).hasSize(1);
    }

    @Test
    void ac3AnApprovedClaimWithoutPaymentGetsNoSignal() {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();

        recovery.recover();

        assertThat(sent.countFor(claimId)).isZero();
        assertThat(payments.paymentsOf(claimId)).isEmpty();
    }

    @Test
    void ac3AnApprovedClaimWhosePaymentIsNotRejectedGetsNoSignal() {
        UUID claimId = rejectedClaim();
        reopenWithoutSignal(claimId);
        QuarkusTransaction.requiringNew().run(() -> PaymentEntity.update("status = ?1 where claimId = ?2",
                PaymentStatus.PAID, claimId));

        recovery.recover();

        assertThat(sent.countFor(claimId)).isZero();
    }
}
