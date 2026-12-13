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
 * A payment that fails because a concurrent delivery recorded it is acknowledged, not dead-lettered.
 */
@QuarkusTest
@TestProfile(RacedPaymentProfile.class)
class ClaimApprovedRaceTest {

    private static final String DEAD_LETTER_TOPIC = "claim-approved-payments-dlq";

    @Inject
    PaymentService payments;

    @Test
    void ac3APaymentRecordedByAConcurrentDeliveryIsStillAcked() {
        UUID claimId = UUID.randomUUID();
        UUID next = UUID.randomUUID();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());
        ClaimApprovedMessages.publish(next, ClaimApprovedMessages.marie(next), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(60)).untilAsserted(
                () -> assertThat(payments.paymentsOf(next)).hasSize(1));
        assertThat(payments.paymentsOf(claimId)).hasSize(1);
        assertThat(KafkaTopic.recordsWithKey(DEAD_LETTER_TOPIC, claimId.toString())).isEmpty();
    }
}
