package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.junit.jupiter.api.Test;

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
 * An approval of a claim with no stored proposal is refused with 409 and changes nothing.
 */
@QuarkusTest
class DecisionWithoutEstimateTest {

    private static final String APPROVED_TOPIC = "claim-approved";

    @Inject
    AuditLog auditLog;

    private static UUID awaitingAdjuster(String proposalJson) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.parse("2026-11-21T10:00:00Z");
            claim.incidentDate = LocalDate.parse("2026-11-20");
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof";
            claim.status = ClaimStatus.AWAITING_ADJUSTER;
            claim.proposalJson = proposalJson;
            claim.persist();
            return claim.id;
        });
    }

    private static Map<String, Object> approval() {
        return Map.of("outcome", "APPROVED", "amount", "4800.00", "adjuster", "j.dupont",
                "rationale", "The repair estimate is fair.");
    }

    private static void approve(UUID id, int status) {
        given().contentType(ContentType.JSON).body(approval()).when().post("/claims/{id}/decision", id)
                .then().statusCode(status);
    }

    @Test
    void ac1AnApprovalWithoutProposalIsRefusedAndTheClaimAndTheAuditLogStayAsTheyWere() {
        UUID id = awaitingAdjuster(null);
        List<AuditEntry> entriesBefore = auditLog.entriesOf(id.toString());

        approve(id, 409);

        ClaimResponse claim = given().when().get("/claims/{id}", id).then().statusCode(200).extract()
                .as(ClaimResponse.class);
        assertThat(claim.status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        assertThat(claim.decision()).isNull();
        assertThat(claim.reserveAmount()).isNull();
        assertThat(auditLog.entriesOf(id.toString())).isEqualTo(entriesBefore);
    }

    @Test
    void ac2AnApprovalWithoutProposalWritesNoOutboxMessage() {
        UUID id = awaitingAdjuster(null);
        // A valid claim approved afterwards: once its message is read, a message of the refused claim would be too.
        UUID other = awaitingAdjuster(Proposals.generous());

        approve(id, 409);
        approve(other, 200);

        await().atMost(Duration.ofSeconds(60)).untilAsserted(
                () -> assertThat(KafkaTopic.recordsWithKey(APPROVED_TOPIC, other.toString())).isNotEmpty());
        assertThat(KafkaTopic.recordsWithKey(APPROVED_TOPIC, id.toString())).isEmpty();
    }
}
