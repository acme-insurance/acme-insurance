package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimApproved;
import org.acme.api.claims.ClaimRejected;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.outbox.Outbox;
import org.acme.outbox.OutboxEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestProfile(OutboxProfile.class)
class ClaimApprovedOutboxTest {

    @Inject
    Outbox outbox;

    @Inject
    ObjectMapper mapper;

    @BeforeEach
    @AfterEach
    void clean() {
        ((FailingOutbox) outbox).reset();
        QuarkusTransaction.requiringNew().run(() ->
                ClaimEntity.<ClaimEntity>listAll().forEach(ClaimEntity::delete));
    }

    private static UUID awaitingAdjuster(String policyNumber) {
        return awaitingAdjuster(policyNumber, Proposals.generous());
    }

    private static UUID awaitingAdjuster(String policyNumber, String proposalJson) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = policyNumber;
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

    private static ValidatableResponse decide(UUID id, Map<String, Object> body) {
        return given().contentType(ContentType.JSON).body(body).when().post("/claims/{id}/decision", id).then();
    }

    private static Map<String, Object> approval() {
        return Map.of("outcome", "APPROVED", "amount", "4800.00", "adjuster", "j.dupont",
                "rationale", "The repair estimate is fair.");
    }

    private static Map<String, Object> rejection() {
        return Map.of("outcome", "REJECTED", "adjuster", "j.dupont", "rationale", "The estimate does not match.");
    }

    private static ClaimResponse read(UUID id) {
        return given().when().get("/claims/{id}", id).then().statusCode(200).extract().as(ClaimResponse.class);
    }

    private List<OutboxEvent> eventsOf(UUID claimId) {
        return outbox.list().stream().filter(event -> event.payload().contains(claimId.toString())).toList();
    }

    private void assertNothingDecided(UUID id) {
        ClaimResponse claim = read(id);
        assertThat(claim.status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        assertThat(claim.decision()).isNull();
        assertThat(eventsOf(id)).isEmpty();
    }

    @Test
    void ac1ApprovingStoresOneClaimApprovedRow() {
        UUID id = awaitingAdjuster("CAR-2024-0042");

        decide(id, approval()).statusCode(200);

        List<OutboxEvent> events = eventsOf(id);
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().type()).isEqualTo("ClaimApproved");
        ClaimApproved event = mapper.readValue(events.getFirst().payload(), ClaimApproved.class);
        assertThat(event.claimId()).isEqualTo(id);
        assertThat(event.policyNumber()).isEqualTo("CAR-2024-0042");
        assertThat(event.customerId()).isEqualTo("C-1001");
        assertThat(event.amount()).isEqualByComparingTo(new BigDecimal("4800.00"));
        assertThat(event.currency()).isEqualTo("EUR");
        assertThat(event.approvedAt()).isEqualTo(read(id).decision().decidedAt());
    }

    @Test
    void ac2AFailingOutboxFailsTheRequestAndStoresNoDecision() {
        UUID id = awaitingAdjuster("CAR-2024-0042");
        ((FailingOutbox) outbox).failOnWrite();

        decide(id, approval()).statusCode(500);

        assertNothingDecided(id);
    }

    @Test
    void ac3ARejectionStoresOneClaimRejectedRow() {
        UUID id = awaitingAdjuster("CAR-2024-0042");

        decide(id, rejection()).statusCode(200);

        assertThat(read(id).status()).isEqualTo(ClaimStatus.REJECTED);
        List<OutboxEvent> events = eventsOf(id);
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().type()).isEqualTo("ClaimRejected");
        ClaimRejected event = mapper.readValue(events.getFirst().payload(), ClaimRejected.class);
        assertThat(event.claimId()).isEqualTo(id);
        assertThat(event.policyNumber()).isEqualTo("CAR-2024-0042");
        assertThat(event.customerId()).isEqualTo("C-1001");
        assertThat(event.rejectedAt()).isEqualTo(read(id).decision().decidedAt());
    }

    @Test
    void ac3RejectedPayloadHoldsNeitherTheAdjusterNorTheRationale() {
        UUID id = awaitingAdjuster("CAR-2024-0042");

        decide(id, rejection()).statusCode(200);

        String payload = eventsOf(id).getFirst().payload();
        assertThat(payload).doesNotContain("j.dupont").doesNotContain("The estimate does not match.");
    }

    @Test
    void ac3AFailingOutboxFailsTheRejectionAndStoresNoDecision() {
        UUID id = awaitingAdjuster("CAR-2024-0042");
        ((FailingOutbox) outbox).failOnWrite();

        decide(id, rejection()).statusCode(500);

        assertNothingDecided(id);
    }

    @Test
    void ac4ApprovingWritesNoClaimRejectedRow() {
        UUID id = awaitingAdjuster("CAR-2024-0042");

        decide(id, approval()).statusCode(200);

        assertThat(eventsOf(id)).extracting(OutboxEvent::type).containsExactly("ClaimApproved");
    }

    @Test
    void ac4AnUnknownPolicyFailsTheRequestAndStoresNoDecision() {
        UUID id = awaitingAdjuster("UNKNOWN-0000");

        decide(id, approval()).statusCode(500);

        assertNothingDecided(id);
    }

    @Test
    void ac1AnApprovalAboveTheEstimateGets400AndWritesNoOutboxRow() {
        UUID id = awaitingAdjuster("CAR-2024-0042", Proposals.withEstimateTotal("5100.00", true));
        Map<String, Object> body = new java.util.HashMap<>(approval());
        body.put("amount", "5100.01");

        decide(id, body).statusCode(400);

        assertNothingDecided(id);
    }
}
