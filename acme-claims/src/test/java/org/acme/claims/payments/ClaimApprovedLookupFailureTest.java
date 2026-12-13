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
 * A message whose payment and duplicate lookup both fail is nacked and goes to the dead-letter topic.
 */
@QuarkusTest
@TestProfile(LookupFailingPaymentProfile.class)
class ClaimApprovedLookupFailureTest {

    private static final String DEAD_LETTER_TOPIC = "claim-approved-payments-dlq";

    @Inject
    LookupFailingPaymentService payments;

    @Test
    void ac1AndAc2AFailedLookupGoesToTheDeadLetterTopicAndNothingIsRecorded() {
        UUID claimId = UUID.randomUUID();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(60)).untilAsserted(
                () -> assertThat(KafkaTopic.recordsWithKey(DEAD_LETTER_TOPIC, claimId.toString())).hasSize(1));
        assertThat(payments.attemptsFor(claimId)).isEqualTo(1);
        assertThat(payments.committed()).isEmpty();
    }
}
