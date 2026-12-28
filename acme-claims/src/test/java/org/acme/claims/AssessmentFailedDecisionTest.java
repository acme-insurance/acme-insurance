package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import org.acme.api.claims.AdjusterClaimResponse;
import org.acme.api.claims.ClaimApproved;
import org.acme.api.claims.ClaimOutcome;
import org.acme.api.claims.ClaimRejected;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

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
 * An adjuster can decide a claim whose assessment failed. It has no stored proposal, so the adjuster sets the amount.
 */
@QuarkusTest
class AssessmentFailedDecisionTest {

    @Inject
    ObjectMapper mapper;

    @BeforeEach
    @AfterEach
    void clean() {
        ClaimCleanup.deleteAll();
    }

    private static UUID store(ClaimStatus status, String proposalJson) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.parse("2026-11-21T10:00:00Z");
            claim.incidentDate = LocalDate.parse("2026-11-20");
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof";
            claim.status = status;
            claim.proposalJson = proposalJson;
            if (status == ClaimStatus.ASSESSMENT_FAILED) {
                claim.failureStep = "damage";
                claim.failureReason = "The model timed out";
            }
            claim.persist();
            return claim.id;
        });
    }

    private static ValidatableResponse decide(UUID id, Map<String, Object> body) {
        return given().contentType(ContentType.JSON).body(body).when().post("/claims/{id}/decision", id).then();
    }

    private static ClaimResponse read(UUID id) {
        return given().when().get("/claims/{id}", id).then().statusCode(200).extract().as(ClaimResponse.class);
    }

    private static List<AdjusterClaimResponse> queue() {
        return List.of(given().when().get("/adjuster/claims").then().statusCode(200)
                .extract().as(AdjusterClaimResponse[].class));
    }

    private static List<ConsumerRecord<String, String>> awaitMessages(String topic, UUID claimId) {
        return await().atMost(Duration.ofSeconds(60))
                .until(() -> KafkaTopic.recordsWithKey(topic, claimId.toString()), records -> !records.isEmpty());
    }

    @Test
    void ac1TheQueueListsAFailedClaimWithTheFailedStepAndNoAmount() {
        UUID id = store(ClaimStatus.ASSESSMENT_FAILED, null);

        List<AdjusterClaimResponse> claims = queue();

        assertThat(claims).hasSize(1);
        AdjusterClaimResponse listed = claims.getFirst();
        assertThat(listed.id()).isEqualTo(id);
        assertThat(listed.payableAmount()).isNull();
        assertThat(listed.routingReasons()).singleElement().asString().contains("damage");
    }

    @Test
    void ac2RejectingAFailedClaimRejectsItAndSendsClaimRejected() {
        UUID id = store(ClaimStatus.ASSESSMENT_FAILED, null);

        decide(id, Map.of("outcome", "REJECTED", "adjuster", "j.dupont", "rationale", "The documents do not match."))
                .statusCode(200);

        assertThat(read(id).status()).isEqualTo(ClaimStatus.REJECTED);
        ClaimRejected event = mapper.readValue(awaitMessages("claim-rejected", id).getFirst().value(),
                ClaimRejected.class);
        assertThat(event.claimId()).isEqualTo(id);
    }

    @Test
    void ac3ApprovingAFailedClaimWithoutProposalApprovesTheAmountAndSendsClaimApproved() {
        UUID id = store(ClaimStatus.ASSESSMENT_FAILED, null);

        decide(id, Map.of("outcome", "APPROVED", "amount", "3200.00", "adjuster", "j.dupont",
                "rationale", "The documents show a fair repair.")).statusCode(200);

        ClaimResponse stored = read(id);
        assertThat(stored.status()).isIn(ClaimStatus.APPROVED, ClaimStatus.PAID);
        assertThat(stored.decision().outcome()).isEqualTo(ClaimOutcome.APPROVED);
        assertThat(stored.decision().amount()).isEqualByComparingTo("3200.00");
        ClaimApproved event = mapper.readValue(awaitMessages("claim-approved", id).getFirst().value(),
                ClaimApproved.class);
        assertThat(event.amount()).isEqualByComparingTo(new BigDecimal("3200.00"));
    }

    @Test
    void ac4AnApprovalAboveTheEstimateOfAnAwaitingClaimStillGets400() {
        UUID id = store(ClaimStatus.AWAITING_ADJUSTER, Proposals.withEstimateTotal("5100.00", true));

        decide(id, Map.of("outcome", "APPROVED", "amount", "5100.01", "adjuster", "j.dupont",
                "rationale", "Above the estimate.")).statusCode(400);

        assertThat(read(id).status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
    }
}
