package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The reserve follows the decision of an adjuster and commits with it.
 */
@QuarkusTest
@TestProfile(OutboxProfile.class)
class ClaimReserveTest {

    @Inject
    org.acme.outbox.Outbox outbox;

    @BeforeEach
    @AfterEach
    void clean() {
        ((FailingOutbox) outbox).reset();
        QuarkusTransaction.requiringNew().run(() ->
                ClaimEntity.<ClaimEntity>listAll().forEach(ClaimEntity::delete));
    }

    private static UUID awaitingClaimWithReserve4800() {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.parse("2026-11-21T10:00:00Z");
            claim.incidentDate = LocalDate.parse("2026-11-20");
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof";
            claim.status = ClaimStatus.AWAITING_ADJUSTER;
            claim.proposalJson = Proposals.generous();
            claim.reserveAmount = new BigDecimal("4800.00");
            claim.persist();
            return claim.id;
        });
    }

    private static Map<String, Object> decision(String outcome, String amount) {
        Map<String, Object> body = new HashMap<>();
        body.put("outcome", outcome);
        body.put("adjuster", "j.dupont");
        body.put("rationale", "Checked.");
        if (amount != null) {
            body.put("amount", amount);
        }
        return body;
    }

    private static ClaimResponse read(UUID id) {
        return given().when().get("/claims/{id}", id).then().statusCode(200).extract().as(ClaimResponse.class);
    }

    @Test
    void ac2ApprovingSetsTheReserveToTheApprovedAmount() {
        UUID id = awaitingClaimWithReserve4800();

        given().contentType(ContentType.JSON).body(decision("APPROVED", "4500.00")).when()
                .post("/claims/{id}/decision", id).then().statusCode(200);

        assertThat(read(id).reserveAmount()).isEqualByComparingTo("4500.00");
    }

    @Test
    void ac3RejectingSetsTheReserveToZero() {
        UUID id = awaitingClaimWithReserve4800();

        given().contentType(ContentType.JSON).body(decision("REJECTED", null)).when()
                .post("/claims/{id}/decision", id).then().statusCode(200);

        assertThat(read(id).reserveAmount()).isEqualByComparingTo("0.00");
    }

    @Test
    void ac4AnEventThatCannotBeStoredLeavesTheReserveAtItsValue() {
        UUID id = awaitingClaimWithReserve4800();
        ((FailingOutbox) outbox).failOnWrite();

        given().contentType(ContentType.JSON).body(decision("APPROVED", "4500.00")).when()
                .post("/claims/{id}/decision", id).then().statusCode(500);

        assertThat(read(id).reserveAmount()).isEqualByComparingTo("4800.00");
    }
}
