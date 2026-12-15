package org.acme.claims.payments;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.PaymentStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.ClaimEntity;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The time of the bank's answer is called recordedAt, for paid and rejected payments.
 */
@QuarkusTest
@TestProfile(InvalidIbanProfile.class)
class PaymentRecordedAtTest {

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

    @Test
    void ac1ARejectedPaymentExposesTheTimeOfTheAnswerAsRecordedAt() {
        UUID id = UUID.randomUUID();
        Instant before = Instant.now();

        payments.pay(UUID.randomUUID().toString(), id, "CAR-2024-0042", new BigDecimal("4800.00"), "EUR");

        Payment payment = payments.paymentsOf(id).getFirst();
        assertThat(payment.status()).isEqualTo(PaymentStatus.REJECTED);
        assertThat(payment.recordedAt()).isAfterOrEqualTo(before.minusSeconds(1)).isBeforeOrEqualTo(Instant.now());
        assertThat(java.util.Arrays.stream(Payment.class.getRecordComponents()).map(c -> c.getName()))
                .doesNotContain("paidAt");
    }

    @Test
    void ac2AnAcceptedPaymentHasRecordedAtSetToTheTimeOfTheAnswer() {
        UUID id = UUID.randomUUID();
        Instant before = Instant.now();

        payments.pay(UUID.randomUUID().toString(), id, "HOME-2024-0001", new BigDecimal("100.00"), "EUR");

        Payment payment = payments.paymentsOf(id).getFirst();
        assertThat(payment.status()).isEqualTo(PaymentStatus.PAID);
        assertThat(payment.recordedAt()).isAfterOrEqualTo(before.minusSeconds(1)).isBeforeOrEqualTo(Instant.now());
    }

    @Test
    void ac4TheJsonOfARejectedPaymentHasRecordedAtAndNoPaidAt() {
        UUID id = storedClaim();
        payments.pay(UUID.randomUUID().toString(), id, "CAR-2024-0042", new BigDecimal("4800.00"), "EUR");

        Map<String, Object> json = given().when().get("/claims/{id}/payments", id).then().statusCode(200)
                .extract().jsonPath().getMap("[0]");

        assertThat(json).containsKey("recordedAt").doesNotContainKey("paidAt");
        assertThat(json.get("status")).isEqualTo("REJECTED");
    }
}
