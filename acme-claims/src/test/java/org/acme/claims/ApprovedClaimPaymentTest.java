package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.payments.ClaimApprovedOffsets;
import org.acme.claims.payments.Payment;
import org.acme.claims.payments.PaymentService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Marie's claim, approved through the REST API, is paid once after the outbox relays the event.
 */
@QuarkusTest
class ApprovedClaimPaymentTest {

    @Inject
    PaymentService payments;

    @Test
    void ac4ApprovingMariesClaimThroughTheApiRecordsOnePayment() {
        UUID id = QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.parse("2026-11-21T10:00:00Z");
            claim.incidentDate = LocalDate.parse("2026-11-20");
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the car";
            claim.status = ClaimStatus.AWAITING_ADJUSTER;
            claim.proposalJson = Proposals.generous();
            claim.persist();
            return claim.id;
        });

        given().contentType(ContentType.JSON).body(Map.of("outcome", "APPROVED", "amount", "4800.00",
                "adjuster", "j.dupont", "rationale", "The repair estimate is fair.")).when()
                .post("/claims/{id}/decision", id).then().statusCode(200);

        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertThat(payments.paymentsOf(id)).isNotEmpty());
        // Every relayed claim-approved record is processed, so a second payment would already be recorded.
        ClaimApprovedOffsets.awaitAllAcknowledged();
        List<Payment> recorded = payments.paymentsOf(id);
        assertThat(recorded).hasSize(1);
        assertThat(recorded.getFirst().amount()).isEqualByComparingTo(new BigDecimal("4800.00"));
        assertThat(recorded.getFirst().currency()).isEqualTo("EUR");
    }
}
