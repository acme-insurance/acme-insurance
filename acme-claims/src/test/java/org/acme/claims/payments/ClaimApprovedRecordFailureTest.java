package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.claims.KafkaTopic;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * A stored payment whose answer could not be recorded the first time is recorded in the same delivery.
 */
@QuarkusTest
@TestProfile(InvalidIbanProfile.class)
class ClaimApprovedRecordFailureTest {

    private static final String DEAD_LETTER_TOPIC = "claim-approved-payments-dlq";

    @Inject
    PaymentService payments;

    @Inject
    FailingClaimPaymentRecorder recorder;

    private static String acceptedByTheBank(UUID claimId) {
        return ClaimApprovedMessages.marie(claimId).replace("CAR-2024-0042", "CAR-2024-0043");
    }

    @Test
    void ac1AnAcceptedPaymentWhoseAnswerFailedToRecordMakesTheClaimPaidWithOnePayment() {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        recorder.failTimes(claimId, 1);

        ClaimApprovedMessages.publish(claimId, acceptedByTheBank(claimId), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(
                () -> assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.PAID));
        assertThat(payments.paymentsOf(claimId)).hasSize(1);
        ClaimApprovedOffsets.awaitAllAcknowledged();
        assertThat(KafkaTopic.recordsWithKey(DEAD_LETTER_TOPIC, claimId.toString())).isEmpty();
    }

    @Test
    void ac2ARejectedPaymentWhoseAnswerFailedToRecordMakesTheClaimPaymentRejected() {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        recorder.failTimes(claimId, 1);

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(ClaimPaymentWorkflowTest.statusOf(claimId))
                .isEqualTo(ClaimStatus.PAYMENT_REJECTED));
    }

    @Test
    void ac3ACorrectedIbanPaysTheClaimOfAnAnswerRecordedOnTheSecondAttempt() {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        recorder.failTimes(claimId, 1);
        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(ClaimPaymentWorkflowTest.statusOf(claimId))
                .isEqualTo(ClaimStatus.PAYMENT_REJECTED));

        int status = given().contentType(ContentType.JSON).body(Map.of("iban", IbanTest.FRENCH_IBAN)).when()
                .post("/claims/{id}/payment/iban", claimId).statusCode();

        assertThat(status).isEqualTo(202);
        await().atMost(Duration.ofSeconds(30)).untilAsserted(
                () -> assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.PAID));
    }

    @Test
    void ac1AnAnswerThatFailsToRecordOnBothRunsSendsTheMessageToTheDeadLetterTopic() {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        recorder.failTimes(claimId, 2);

        ClaimApprovedMessages.publish(claimId, acceptedByTheBank(claimId), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(
                () -> assertThat(KafkaTopic.recordsWithKey(DEAD_LETTER_TOPIC, claimId.toString())).hasSize(1));
        assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.APPROVED);
        assertThat(payments.paymentsOf(claimId)).hasSize(1);
    }
}
