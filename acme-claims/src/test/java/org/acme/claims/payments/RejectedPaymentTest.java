package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.claims.KafkaTopic;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * A rejection by the bank is an answer: it is recorded, acknowledged and not retried.
 */
@QuarkusTest
@TestProfile(InvalidIbanProfile.class)
class RejectedPaymentTest {

    private static final String DEAD_LETTER_TOPIC = "claim-approved-payments-dlq";

    @Inject
    PaymentService payments;

    @Test
    void ac2ThePaymentOfAListedPolicyIsRejectedWithInvalidIban() {
        UUID claimId = UUID.randomUUID();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(payments.paymentsOf(claimId)).hasSize(1);
            Payment payment = payments.paymentsOf(claimId).getFirst();
            assertThat(payment.status()).isEqualTo(PaymentStatus.REJECTED);
            assertThat(payment.rejectionReason()).isEqualTo(RejectionReason.INVALID_IBAN);
        });
    }

    @Test
    void ac3ARejectedPaymentLeavesNoMessageInTheDeadLetterTopic() {
        UUID claimId = UUID.randomUUID();
        UUID later = UUID.randomUUID();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());
        ClaimApprovedMessages.publish(later, ClaimApprovedMessages.marie(later), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(payments.paymentsOf(claimId)).hasSize(1);
            assertThat(payments.paymentsOf(claimId).getFirst().status()).isEqualTo(PaymentStatus.REJECTED);
            assertThat(payments.paymentsOf(later)).hasSize(1);
        });
        await().during(Duration.ofSeconds(3)).atMost(Duration.ofSeconds(10)).untilAsserted(
                () -> assertThat(KafkaTopic.recordsWithKey(DEAD_LETTER_TOPIC, claimId.toString())).isEmpty());
    }

    @Test
    void ac4TheSameMessageDeliveredAgainKeepsOneRejectedPaymentWithOneAttempt() {
        UUID claimId = UUID.randomUUID();
        UUID later = UUID.randomUUID();
        String outboxId = UUID.randomUUID().toString();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), outboxId);
        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), outboxId);
        ClaimApprovedMessages.publish(later, ClaimApprovedMessages.marie(later), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(payments.paymentsOf(claimId)).hasSize(1);
            assertThat(payments.paymentsOf(later)).hasSize(1);
        });
        await().during(Duration.ofSeconds(3)).atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(payments.paymentsOf(claimId)).hasSize(1);
            Payment payment = payments.paymentsOf(claimId).getFirst();
            assertThat(payment.status()).isEqualTo(PaymentStatus.REJECTED);
            assertThat(payment.attempts()).isEqualTo(1);
        });
    }
}
