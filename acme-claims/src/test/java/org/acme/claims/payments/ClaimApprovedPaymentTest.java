package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Payments pays an approved claim once, even when its message is delivered twice.
 */
@QuarkusTest
class ClaimApprovedPaymentTest {

    @Inject
    PaymentService payments;

    @Test
    void ac1ApprovedClaimIsPaidItsApprovedAmount() {
        UUID claimId = UUID.randomUUID();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            List<Payment> recorded = payments.paymentsOf(claimId);
            assertThat(recorded).hasSize(1);
            assertThat(recorded.getFirst().claimId()).isEqualTo(claimId);
            assertThat(recorded.getFirst().amount()).isEqualByComparingTo(new BigDecimal("4800.00"));
            assertThat(recorded.getFirst().currency()).isEqualTo("EUR");
        });
    }

    @Test
    void ac2TheSameMessageDeliveredTwiceIsPaidOnce() {
        UUID claimId = UUID.randomUUID();
        UUID later = UUID.randomUUID();
        String outboxId = UUID.randomUUID().toString();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), outboxId);
        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), outboxId);
        // A later message proves the duplicate was consumed first: they share a partition only by chance, so wait
        // for both claims.
        ClaimApprovedMessages.publish(later, ClaimApprovedMessages.marie(later), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(payments.paymentsOf(claimId)).hasSize(1);
            assertThat(payments.paymentsOf(later)).hasSize(1);
        });
        // Once every message is consumed, the duplicate has been handled: check again.
        ClaimApprovedOffsets.awaitAllAcknowledged();
        assertThat(payments.paymentsOf(claimId)).hasSize(1);
    }

    @Test
    void ac2TwoMessagesWithDifferentOutboxIdsForTheSameClaimAreStillPaidOnce() {
        UUID claimId = UUID.randomUUID();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());
        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(payments.paymentsOf(claimId)).hasSize(1));
        ClaimApprovedOffsets.awaitAllAcknowledged();
        assertThat(payments.paymentsOf(claimId)).hasSize(1);
    }
}
