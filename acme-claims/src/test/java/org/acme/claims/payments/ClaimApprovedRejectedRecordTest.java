package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.claims.KafkaTopic;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * A record that Payments cannot read, or that has no {@code outbox-id}, goes to the dead-letter topic and leaves no
 * payment.
 */
@QuarkusTest
class ClaimApprovedRejectedRecordTest {

    private static final String DEAD_LETTER_TOPIC = "claim-approved-payments-dlq";

    @Inject
    PaymentService payments;

    @Test
    void ac3AnInvalidValueGoesToTheDeadLetterTopicAndTheNextMessageIsPaid() {
        UUID badClaimId = UUID.randomUUID();
        UUID nextClaimId = UUID.randomUUID();

        ClaimApprovedMessages.publish(badClaimId, "this is not json", UUID.randomUUID().toString());
        ClaimApprovedMessages.publish(nextClaimId, ClaimApprovedMessages.marie(nextClaimId),
                UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> {
            assertThat(payments.paymentsOf(nextClaimId)).hasSize(1);
            assertThat(KafkaTopic.recordsWithKey(DEAD_LETTER_TOPIC, badClaimId.toString())).hasSize(1);
        });
        assertThat(payments.paymentsOf(badClaimId)).isEmpty();
    }

    @Test
    void ac4AMessageWithoutOutboxIdGoesToTheDeadLetterTopicAndIsNotPaid() {
        UUID claimId = UUID.randomUUID();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), null);

        await().atMost(Duration.ofSeconds(60)).untilAsserted(
                () -> assertThat(KafkaTopic.recordsWithKey(DEAD_LETTER_TOPIC, claimId.toString())).hasSize(1));
        assertThat(payments.paymentsOf(claimId)).isEmpty();
    }
}
