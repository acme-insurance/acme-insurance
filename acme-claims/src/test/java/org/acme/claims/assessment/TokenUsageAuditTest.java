package org.acme.claims.assessment;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import dev.langchain4j.model.chat.request.ChatRequest;
import io.quarkus.test.junit.QuarkusTest;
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
 * Marie's claim through the real agents on a stub chat model: the token usage in the details of each agent entry.
 */
@QuarkusTest
class TokenUsageAuditTest {

    private static final List<String> AGENTS = List.of("EstimateAgent", "DamageAgent", "FraudAgent",
            "CustomerViewAgent");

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
        UUID id = given().contentType(ContentType.JSON).body(body).when().post("/claims")
                .then().statusCode(201).extract().as(ClaimResponse.class).id();
        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(100)).untilAsserted(() ->
                assertThat(status(id)).isEqualTo(ClaimStatus.AWAITING_ADJUSTER));
        return id;
    }

    private static ClaimStatus status(UUID id) {
        return given().when().get("/claims/{id}", id).then().statusCode(200).extract().as(ClaimResponse.class)
                .status();
    }

    private JsonNode detailsOf(UUID id, String actor) {
        List<AuditEntry> entries = auditLog.entriesOf(id.toString()).stream()
                .filter(entry -> entry.actor().equals(actor)).toList();
        assertThat(entries).hasSize(1);
        return mapper.readTree(entries.getFirst().details());
    }

    @Test
    void ac1EachOfTheFourAgentEntriesRecordsTheTokensOfItsCall() {
        model.reportTokens(100, 20);

        UUID id = registerMarie();

        for (String agent : AGENTS) {
            JsonNode usage = detailsOf(id, agent).get("tokenUsage");
            assertThat(usage.get("inputTokens").asInt()).as(agent).isEqualTo(100);
            assertThat(usage.get("outputTokens").asInt()).as(agent).isEqualTo(20);
        }
    }

    @Test
    void ac2AGuardrailRepromptCountsTheTokensOfBothRequests() {
        model.reportTokens(100, 20);
        AtomicInteger fraudCalls = new AtomicInteger();
        model.answerWith((ChatRequest request) -> {
            String prompt = request.messages().toString();
            if (prompt.contains("score how suspicious") && fraudCalls.getAndIncrement() == 0) {
                return "{\"signals\":[]}";
            }
            return answerFor(prompt);
        });

        UUID id = registerMarie();

        assertThat(fraudCalls).hasValue(2);
        JsonNode fraud = detailsOf(id, "FraudAgent").get("tokenUsage");
        assertThat(fraud.get("inputTokens").asInt()).isEqualTo(200);
        assertThat(fraud.get("outputTokens").asInt()).isEqualTo(40);
        JsonNode damage = detailsOf(id, "DamageAgent").get("tokenUsage");
        assertThat(damage.get("inputTokens").asInt()).isEqualTo(100);
    }

    @Test
    void ac3AModelThatReportsNoUsageRecordsNullAndAReportedZeroStaysZero() {
        UUID unreported = registerMarie();

        for (String agent : AGENTS) {
            JsonNode details = detailsOf(unreported, agent);
            assertThat(details.has("tokenUsage")).as(agent).isTrue();
            assertThat(details.get("tokenUsage").isNull()).as(agent).isTrue();
        }

        model.reportTokens(0, 0);
        UUID zero = registerMarie();

        for (String agent : AGENTS) {
            JsonNode usage = detailsOf(zero, agent).get("tokenUsage");
            assertThat(usage.get("inputTokens").asInt()).as(agent).isZero();
            assertThat(usage.get("outputTokens").asInt()).as(agent).isZero();
        }
    }

    @Test
    void ac3MarieReachesTheAdjusterWithTheDefaultTokenBudget() {
        model.reportTokens(100, 20);

        UUID id = registerMarie();

        assertThat(status(id)).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
    }
}
