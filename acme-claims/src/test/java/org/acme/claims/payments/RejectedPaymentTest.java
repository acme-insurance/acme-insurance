package org.acme.claims.payments;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.api.claims.PaymentResponse;
import org.acme.api.claims.PaymentStatus;
import org.acme.api.claims.RejectionReason;
import org.acme.claims.ClaimEntity;
import org.acme.claims.KafkaTopic;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static io.restassured.RestAssured.given;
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

    @Test
    void ac2TheEndpointReturnsRejectedWithTheReasonName() {
        UUID id = QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.now();
            claim.incidentDate = LocalDate.of(2026, 11, 20);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof";
            claim.documentIds = new ArrayList<>(List.of("DOC-EST-1001"));
            claim.status = ClaimStatus.REGISTERED;
            claim.persist();
            return claim.id;
        });
        payments.pay(UUID.randomUUID().toString(), id, "CAR-2024-0042", new BigDecimal("4800.00"), "EUR");

        List<PaymentResponse> response = given().when().get("/claims/{id}/payments", id).then().statusCode(200)
                .extract().jsonPath().getList(".", PaymentResponse.class);

        assertThat(response).hasSize(1);
        assertThat(response.getFirst().status()).isEqualTo(PaymentStatus.REJECTED);
        assertThat(response.getFirst().rejectionReason())
                .isEqualTo(RejectionReason.INVALID_IBAN);
    }
}
