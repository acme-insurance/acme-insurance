package org.acme.claims.payments;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.api.claims.PaymentResponse;
import org.acme.api.claims.PaymentStatus;
import org.acme.claims.ClaimEntity;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reading the payments of a claim over REST.
 */
@QuarkusTest
class ClaimPaymentsEndpointTest {

    @Inject
    PaymentService payments;

    private static UUID storedClaim() {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.now();
            claim.incidentDate = LocalDate.of(2026, 11, 20);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof, the hood and the windscreen";
            claim.documentIds = new ArrayList<>(List.of("DOC-EST-1001"));
            claim.status = ClaimStatus.REGISTERED;
            claim.persist();
            return claim.id;
        });
    }

    private static List<PaymentResponse> read(UUID id) {
        return given().when().get("/claims/{id}/payments", id).then().statusCode(200).extract().jsonPath()
                .getList(".", PaymentResponse.class);
    }

    @Test
    void ac1AClaimWithOnePaymentReturnsItWithItsAmount() {
        UUID id = storedClaim();
        payments.pay(UUID.randomUUID().toString(), id, "CAR-2024-0042", new BigDecimal("4800.00"), "EUR");

        List<PaymentResponse> response = read(id);

        assertThat(response).hasSize(1);
        assertThat(response.getFirst().amount()).isEqualByComparingTo("4800.00");
        assertThat(response.getFirst().currency()).isEqualTo("EUR");
        assertThat(response.getFirst().status()).isEqualTo(PaymentStatus.PAID);
        assertThat(response.getFirst().rejectionReason()).isNull();
    }

    @Test
    void ac2AClaimWithoutPaymentReturnsAnEmptyList() {
        assertThat(read(storedClaim())).isEmpty();
    }

    @Test
    void ac3AnUnknownClaimIsNotFound() {
        given().when().get("/claims/{id}/payments", UUID.randomUUID()).then().statusCode(404);
    }
}
