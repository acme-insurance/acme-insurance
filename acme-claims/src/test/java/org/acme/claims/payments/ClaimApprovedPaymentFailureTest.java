package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.claims.KafkaTopic;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * A message that Payments cannot process goes to the dead-letter topic and leaves no payment.
 */
@QuarkusTest
@TestProfile(SwitchablePaymentProfile.class)
class ClaimApprovedPaymentFailureTest {

    private static final String DEAD_LETTER_TOPIC = "claim-approved-payments-dlq";

    @Inject
    PaymentService payments;

    @BeforeEach
    void switchPayments() {
        SwitchablePaymentService.mode = SwitchablePaymentService.Mode.FAIL;
    }

    @Test
    void ac3AFailedPaymentGoesToTheDeadLetterTopicAndIsNotRecorded() {
        UUID claimId = UUID.randomUUID();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(60)).untilAsserted(
                () -> assertThat(KafkaTopic.recordsWithKey(DEAD_LETTER_TOPIC, claimId.toString())).hasSize(1));
        assertThat(payments.paymentsOf(claimId)).isEmpty();
    }
}
