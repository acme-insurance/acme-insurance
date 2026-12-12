package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.audit.AuditLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The decision entry is written in the decision transaction: an outbox that fails leaves no entry.
 */
@QuarkusTest
@TestProfile(OutboxProfile.class)
class DecisionAuditRollbackTest {

    @Inject
    org.acme.outbox.Outbox outbox;

    @Inject
    AuditLog auditLog;

    @BeforeEach
    @AfterEach
    void clean() {
        ((FailingOutbox) outbox).reset();
    }

    @Test
    void ac4AFailingOutboxLeavesTheClaimAwaitingAndTheLogWithoutDecisionEntry() {
        UUID id = QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.parse("2026-11-21T10:00:00Z");
            claim.incidentDate = LocalDate.parse("2026-11-20");
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof";
            claim.status = ClaimStatus.AWAITING_ADJUSTER;
            claim.proposalJson = Proposals.generous();
            claim.persist();
            return claim.id;
        });
        ((FailingOutbox) outbox).failOnWrite();

        given().contentType(ContentType.JSON).body(Map.of("outcome", "APPROVED", "amount", "4800.00",
                "adjuster", "j.dupont", "rationale", "Fine.")).when().post("/claims/{id}/decision", id)
                .then().statusCode(500);

        ClaimResponse claim = given().when().get("/claims/{id}", id).then().statusCode(200).extract()
                .as(ClaimResponse.class);
        assertThat(claim.status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        assertThat(auditLog.entriesOf(id.toString())).noneMatch(entry -> entry.action().equals("decision"));
    }
}
