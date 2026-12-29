package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.claims.KafkaTopic;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * An approval is tried again after a temporary database error, and goes to the dead-letter topic when the error stays
 * or when the message is not valid.
 */
@QuarkusTest
@TestProfile(SwitchablePaymentProfile.class)
class ClaimApprovedRetryTest {

    private static final String DEAD_LETTER_TOPIC = "claim-approved-payments-dlq";

    @Inject
    PaymentService payments;

    private static String acceptedByTheBank(UUID claimId) {
        return ClaimApprovedMessages.marie(claimId).replace("CAR-2024-0042", "CAR-2024-0043");
    }

    @Test
    void ac1ADatabaseErrorThatPassesLeavesTheClaimPaidWithOnePayment() {
        SwitchablePaymentService.mode = SwitchablePaymentService.Mode.FAIL_ONCE_DATABASE;
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();

        ClaimApprovedMessages.publish(claimId, acceptedByTheBank(claimId), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(
                () -> assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.PAID));
        assertThat(payments.paymentsOf(claimId)).hasSize(1);
        ClaimApprovedOffsets.awaitAllAcknowledged();
        assertThat(KafkaTopic.recordsWithKey(DEAD_LETTER_TOPIC, claimId.toString())).isEmpty();
    }

    @Test
    void ac2ADatabaseErrorThatStaysSendsTheMessageToTheDeadLetterTopicAfterTheConfiguredAttempts() {
        SwitchablePaymentService.mode = SwitchablePaymentService.Mode.FAIL_DATABASE;
        UUID claimId = UUID.randomUUID();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(60)).untilAsserted(
                () -> assertThat(KafkaTopic.recordsWithKey(DEAD_LETTER_TOPIC, claimId.toString())).hasSize(1));
        assertThat(SwitchablePaymentService.attemptsFor(claimId)).isEqualTo(3);
    }

    @Test
    void ac3AMessageWithoutOutboxIdGoesToTheDeadLetterTopicAtTheFirstAttempt() {
        UUID claimId = UUID.randomUUID();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), null);

        await().atMost(Duration.ofSeconds(60)).untilAsserted(
                () -> assertThat(KafkaTopic.recordsWithKey(DEAD_LETTER_TOPIC, claimId.toString())).hasSize(1));
        assertThat(SwitchablePaymentService.attemptsFor(claimId)).isZero();
    }

    @Test
    void ac3AMessageThatCannotBeReadGoesToTheDeadLetterTopicAtTheFirstAttempt() {
        UUID claimId = UUID.randomUUID();

        ClaimApprovedMessages.publish(claimId, "not json", UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(60)).untilAsserted(
                () -> assertThat(KafkaTopic.recordsWithKey(DEAD_LETTER_TOPIC, claimId.toString())).hasSize(1));
        assertThat(SwitchablePaymentService.attemptsFor(claimId)).isZero();
    }
}
