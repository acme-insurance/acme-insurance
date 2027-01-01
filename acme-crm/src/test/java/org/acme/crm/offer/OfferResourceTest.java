package org.acme.crm.offer;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.crm.policy.ProductType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class OfferResourceTest {

    @Inject
    AuditLog auditLog;

    @Test
    void ac1_proposedOfferOfMarieIsListedWithTextAndRationale() {
        UUID claimId = UUID.randomUUID();
        long id = store(claimId, HailOfferStatus.PROPOSED);

        List<Map<String, Object>> offers = given().queryParam("status", "PROPOSED").when().get("/offers")
                .then().statusCode(200).extract().jsonPath().getList("$");

        Map<String, Object> offer = offers.stream().filter(o -> claimId.toString().equals(o.get("claimId")))
                .findFirst().orElseThrow();
        assertThat(((Number) offer.get("id")).longValue()).isEqualTo(id);
        assertThat(offer.get("customerId")).isEqualTo("C-1001");
        assertThat(offer.get("text")).isEqualTo("Add hail protection.");
        assertThat(offer.get("rationale")).isEqualTo("Hail claim approved.");
        assertThat(offer.get("status")).isEqualTo("PROPOSED");
    }

    @Test
    void ac2_approvalSetsApprovedAndAuditsOneDecisionWithTheSalesRepAsActor() {
        UUID claimId = UUID.randomUUID();
        long id = store(claimId, HailOfferStatus.PROPOSED);

        decide(id, "APPROVED", "Sam Rep", "Fits Marie").then().statusCode(200);

        assertThat(statusOf(id)).isEqualTo(HailOfferStatus.APPROVED);
        List<AuditEntry> decisions = auditLog.entriesOf(claimId.toString()).stream()
                .filter(entry -> entry.action().equals("offer-decision")).toList();
        assertThat(decisions).hasSize(1);
        assertThat(decisions.getFirst().actor()).isEqualTo("Sam Rep");
        assertThat(decisions.getFirst().details()).contains("APPROVED").contains("Fits Marie");
    }

    @Test
    void ac3_rejectedOfferIsNoLongerListedAsProposed() {
        UUID claimId = UUID.randomUUID();
        long id = store(claimId, HailOfferStatus.PROPOSED);

        decide(id, "REJECTED", "Sam Rep", "Not now").then().statusCode(200);

        assertThat(statusOf(id)).isEqualTo(HailOfferStatus.REJECTED);
        List<Map<String, Object>> offers = given().queryParam("status", "PROPOSED").when().get("/offers")
                .then().statusCode(200).extract().jsonPath().getList("$");
        assertThat(offers).extracting(o -> o.get("claimId")).doesNotContain(claimId.toString());
    }

    @Test
    void ac4_decidedOfferAnswers409AndStaysUnchanged() {
        UUID claimId = UUID.randomUUID();
        long id = store(claimId, HailOfferStatus.PROPOSED);
        decide(id, "APPROVED", "Sam Rep", "Fits Marie").then().statusCode(200);

        decide(id, "REJECTED", "Other Rep", "Changed my mind").then().statusCode(409);

        assertThat(statusOf(id)).isEqualTo(HailOfferStatus.APPROVED);
        assertThat(auditLog.entriesOf(claimId.toString()).stream()
                .filter(entry -> entry.action().equals("offer-decision"))).hasSize(1);
    }

    @Test
    void ac1_deferredOfferAnswers409WithNotProposedMessage() {
        long id = store(UUID.randomUUID(), HailOfferStatus.DEFERRED);

        String body = decide(id, "APPROVED", "Sam Rep", "Fits Marie").then().statusCode(409).extract().asString();

        assertThat(body).contains("not proposed yet").doesNotContain("already decided");
    }

    @Test
    void ac2_approvedAndRejectedOffersAnswer409AlreadyDecided() {
        long approved = store(UUID.randomUUID(), HailOfferStatus.APPROVED);
        long rejected = store(UUID.randomUUID(), HailOfferStatus.REJECTED);

        assertThat(decide(approved, "REJECTED", "Sam Rep", "No").then().statusCode(409).extract().asString())
                .contains("already decided");
        assertThat(decide(rejected, "APPROVED", "Sam Rep", "Yes").then().statusCode(409).extract().asString())
                .contains("already decided");
    }

    @Test
    void ac3_deferredOfferStaysUnchangedAndWritesNoAuditEntry() {
        UUID claimId = UUID.randomUUID();
        long id = store(claimId, HailOfferStatus.DEFERRED);

        decide(id, "APPROVED", "Sam Rep", "Fits Marie").then().statusCode(409);

        assertThat(statusOf(id)).isEqualTo(HailOfferStatus.DEFERRED);
        assertThat(auditLog.entriesOf(claimId.toString())).isEmpty();
    }

    @Test
    void ac5_decisionWithoutNameOrReasonAnswers400() {
        long id = store(UUID.randomUUID(), HailOfferStatus.PROPOSED);

        decide(id, "APPROVED", "", "Fits Marie").then().statusCode(400);
        decide(id, "APPROVED", "Sam Rep", " ").then().statusCode(400);
        given().contentType("application/json").body("{\"outcome\":\"APPROVED\"}").when()
                .post("/offers/{id}/decision", id).then().statusCode(400);

        assertThat(statusOf(id)).isEqualTo(HailOfferStatus.PROPOSED);
    }

    @Test
    void ac1_approvedOffersAreListedOldestFirstWithoutRejectedOnes() {
        UUID newer = UUID.randomUUID();
        UUID older = UUID.randomUUID();
        UUID rejected = UUID.randomUUID();
        store(newer, HailOfferStatus.APPROVED, Instant.parse("2020-01-03T00:00:00Z"));
        store(older, HailOfferStatus.APPROVED, Instant.parse("2020-01-02T00:00:00Z"));
        store(rejected, HailOfferStatus.REJECTED, Instant.parse("2020-01-01T00:00:00Z"));

        List<Map<String, Object>> offers = list("APPROVED");

        assertThat(offers).extracting(o -> o.get("status")).containsOnly("APPROVED");
        assertThat(offers).extracting(o -> o.get("claimId")).doesNotContain(rejected.toString())
                .filteredOn(id -> id.equals(older.toString()) || id.equals(newer.toString()))
                .containsExactly(older.toString(), newer.toString());
    }

    @Test
    void ac2_rejectedOffersAreListedWithoutApprovedOnes() {
        UUID rejected = UUID.randomUUID();
        UUID approved = UUID.randomUUID();
        store(rejected, HailOfferStatus.REJECTED, Instant.parse("2020-01-01T00:00:00Z"));
        store(approved, HailOfferStatus.APPROVED, Instant.parse("2020-01-01T00:00:00Z"));

        List<Map<String, Object>> offers = list("REJECTED");

        assertThat(offers).extracting(o -> o.get("status")).containsOnly("REJECTED");
        assertThat(offers).extracting(o -> o.get("claimId")).contains(rejected.toString())
                .doesNotContain(approved.toString());
    }

    @Test
    void ac3_listWithoutStatusAnswers400() {
        store(UUID.randomUUID(), HailOfferStatus.PROPOSED);

        given().when().get("/offers").then().statusCode(400);
    }

    @Test
    void ac4_listWithUnknownStatusAnswers400() {
        given().queryParam("status", "FOO").when().get("/offers").then().statusCode(400);
    }

    @Test
    void unknownStatusIsNotEchoedAndAllowedValuesAreListed() {
        String body = given().queryParam("status", "FOOBAR").when().get("/offers")
                .then().statusCode(400).extract().asString();

        assertThat(body).doesNotContain("FOOBAR");
        for (HailOfferStatus allowed : HailOfferStatus.values()) {
            if (allowed == HailOfferStatus.DEFERRED) {
                assertThat(body).doesNotContain(allowed.name());
            } else {
                assertThat(body).contains(allowed.name());
            }
        }
    }

    @Test
    void unknownOfferAnswers404() {
        decide(Long.MAX_VALUE, "APPROVED", "Sam Rep", "Fits Marie").then().statusCode(404);
    }

    private static io.restassured.response.Response decide(long id, String outcome, String salesRep, String reason) {
        return given().contentType("application/json")
                .body(Map.of("outcome", outcome, "salesRep", salesRep, "reason", reason))
                .when().post("/offers/{id}/decision", id);
    }

    private static HailOfferStatus statusOf(long id) {
        return QuarkusTransaction.requiringNew().call(() -> ((HailOfferEntity) HailOfferEntity.findById(id)).status);
    }

    private static List<Map<String, Object>> list(String status) {
        return given().queryParam("status", status).when().get("/offers")
                .then().statusCode(200).extract().jsonPath().getList("$");
    }

    private static long store(UUID claimId, HailOfferStatus status) {
        return store(claimId, status, Instant.parse("2020-01-01T00:00:00Z"));
    }

    private static long store(UUID claimId, HailOfferStatus status, Instant createdAt) {
        return QuarkusTransaction.requiringNew().call(() -> {
            HailOfferEntity entity = new HailOfferEntity();
            entity.claimId = claimId;
            entity.customerId = "C-1001";
            entity.policyNumber = "CAR-2024-0042";
            entity.text = "Add hail protection.";
            entity.rationale = "Hail claim approved.";
            entity.status = status;
            entity.productType = ProductType.CAR;
            entity.yearsAsCustomer = 2;
            entity.monthsBeforeRenewal = 3;
            entity.createdAt = createdAt;
            entity.persist();
            return entity.id;
        });
    }
}
