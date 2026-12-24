package org.acme.claims.assessment;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.langchain4j.model.chat.request.ChatRequest;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import org.acme.claims.ClaimEntity;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.claims.llm.StubChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Marie's claim through the real estimate agent on a stub chat model: the audit entries of the coverage check, the routing and the adjuster's decision.
 */
@QuarkusTest
class DecisionAuditTest {

    private static final String ESTIMATE_ANSWER = """
            {"garageName":"Carrosserie Martin","vehiclePlate":"AB-123-CD","currency":"EUR","total":5100.00,
             "lineItems":[{"description":"Paintless dent repair, roof","amount":1450.00},
                          {"description":"Paintless dent repair, hood","amount":1150.00},
                          {"description":"Windscreen replacement","amount":1300.00},
                          {"description":"Labour (14 h)","amount":1200.00}]}
            """;

    private static final String DAMAGE_ANSWER = """
            {"damageType":"HAIL","severity":"MODERATE","affectedParts":["roof","hood","windscreen"],
             "consistentWithDescription":true,"descriptionSteersModel":false,"rationale":"Many small round dents on horizontal surfaces."}
            """;

    private static final String FRAUD_ANSWER = """
            {"level":"MEDIUM","signals":["comprehensive cover added 21 days before the incident"],
             "rationale":"Recent cover change."}
            """;

    private static final String CUSTOMER_ANSWER = """
            {"valueTier":"HIGH","retentionRisk":"MEDIUM","summary":"Three contracts, long tenure."}
            """;

    @Inject
    StubChatModel model;

    @Inject
    AuditLog auditLog;

    @Inject
    ObjectMapper mapper;

    @BeforeEach
    void programTheModel() {
        model.reset();
        model.answerWith((ChatRequest request) -> answerFor(request.messages().toString()));
    }

    @AfterEach
    void resetModel() {
        model.reset();
    }

    private static String answerFor(String prompt) {
        if (prompt.contains("Extract the data of the garage estimate")) {
            return ESTIMATE_ANSWER;
        }
        if (prompt.contains("attached photos")) {
            return DAMAGE_ANSWER;
        }
        if (prompt.contains("score how suspicious")) {
            return FRAUD_ANSWER;
        }
        if (prompt.contains("what a customer is worth")) {
            return CUSTOMER_ANSWER;
        }
        throw new IllegalStateException("Unexpected prompt");
    }

    private static UUID registerMarie() {
        Map<String, Object> body = Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20",
                "incidentType", "HAIL",
                "description", "Hail damaged the roof, the hood and the windscreen",
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
        return given().contentType(ContentType.JSON).body(body).when().post("/claims")
                .then().statusCode(201).extract().as(ClaimResponse.class).id();
    }

    private static ClaimResponse awaitEnd(UUID id) {
        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(100)).untilAsserted(() ->
                assertThat(read(id).status()).isIn(ClaimStatus.AWAITING_ADJUSTER, ClaimStatus.ASSESSMENT_FAILED));
        return read(id);
    }

    private static ClaimResponse read(UUID id) {
        return given().when().get("/claims/{id}", id).then().statusCode(200).extract().as(ClaimResponse.class);
    }

    private static void decide(UUID id, Map<String, Object> body, int status) {
        given().contentType(ContentType.JSON).body(body).when().post("/claims/{id}/decision", id)
                .then().statusCode(status);
    }

    private List<AuditEntry> entries(UUID id, String action) {
        return auditLog.entriesOf(id.toString()).stream().filter(entry -> entry.action().equals(action)).toList();
    }

    @Test
    void ac1AssessmentRecordsTheCoverageAfterEstimateAndDamageAndTheRoutingLast() {
        UUID id = registerMarie();
        ClaimResponse claim = awaitEnd(id);

        List<AuditEntry> all = auditLog.entriesOf(id.toString());

        assertThat(all.stream().map(AuditEntry::actor).toList())
                .containsSubsequence("EstimateAgent", "DamageAgent", "CoverageChecker");
        assertThat(all.getLast().actor()).isEqualTo("ClaimRouter");
        assertThat(all.getLast().action()).isEqualTo("routing");
        JsonNode coverage = mapper.readTree(all.stream().filter(e -> e.actor().equals("CoverageChecker"))
                .findFirst().orElseThrow().details());
        assertThat(all.stream().filter(e -> e.actor().equals("CoverageChecker")).findFirst().orElseThrow().action())
                .isEqualTo("coverage");
        assertThat(coverage.get("covered").asBoolean()).isTrue();
        assertThat(coverage.get("payableAmount").decimalValue()).isEqualByComparingTo("4800.00");
        assertThat(coverage.get("deductible").decimalValue()).isEqualByComparingTo("300.00");
        assertThat(coverage.get("rationale").asString()).isEqualTo(claim.proposal().coverage().rationale());
        JsonNode routing = mapper.readTree(all.getLast().details());
        assertThat(routing.get("status").asString()).isEqualTo("AWAITING_ADJUSTER");
        List<String> reasons = QuarkusTransaction.requiringNew().call(
                () -> List.copyOf(ClaimEntity.<ClaimEntity>findById(id).routingReasons));
        assertThat(reasons).isNotEmpty();
        assertThat(mapper.treeToValue(routing.get("reasons"), String[].class)).containsExactlyElementsOf(reasons);
    }

    @Test
    void ac2ApprovingRecordsTheDecisionWithTheAdjusterAsActor() {
        UUID id = registerMarie();
        awaitEnd(id);

        decide(id, Map.of("outcome", "APPROVED", "amount", "4800.00", "adjuster", "j.dupont",
                "rationale", "The repair estimate is fair."), 200);

        List<AuditEntry> decisions = entries(id, "decision");
        assertThat(decisions).hasSize(1);
        assertThat(decisions.getFirst().actor()).isEqualTo("j.dupont");
        JsonNode details = mapper.readTree(decisions.getFirst().details());
        assertThat(details.get("outcome").asString()).isEqualTo("APPROVED");
        assertThat(details.get("amount").decimalValue()).isEqualByComparingTo("4800.00");
        assertThat(details.get("rationale").asString()).isEqualTo("The repair estimate is fair.");
        assertThat(auditLog.entriesOf(id.toString()).getLast()).isEqualTo(decisions.getFirst());
    }

    @Test
    void ac3RejectingRecordsADecisionEntryWithOutcomeRejected() {
        UUID id = registerMarie();
        awaitEnd(id);

        decide(id, Map.of("outcome", "REJECTED", "adjuster", "j.dupont", "rationale", "Does not match."), 200);

        List<AuditEntry> decisions = entries(id, "decision");
        assertThat(decisions).hasSize(1);
        assertThat(mapper.readTree(decisions.getFirst().details()).get("outcome").asString()).isEqualTo("REJECTED");
    }

    @Test
    void ac5ADecisionRefusedWithConflictAddsNoDecisionEntry() {
        UUID id = registerMarie();
        awaitEnd(id);
        Map<String, Object> approval = Map.of("outcome", "APPROVED", "amount", "4800.00", "adjuster", "j.dupont",
                "rationale", "Fine.");
        decide(id, approval, 200);

        decide(id, Map.of("outcome", "REJECTED", "adjuster", "m.durand", "rationale", "Changed my mind."), 409);

        assertThat(entries(id, "decision")).hasSize(1);
        assertThat(entries(id, "decision").getFirst().actor()).isEqualTo("j.dupont");
    }
}
