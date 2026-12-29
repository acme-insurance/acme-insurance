package org.acme.claims.llm;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.llm.StubChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.langchain4j.model.chat.request.ChatRequest;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;
import tools.jackson.databind.ObjectMapper;

/**
 * Marie's claim with the fraud agent on its own model: the requests, the audit entries and the cost per agent.
 */
@QuarkusTest
@TestProfile(FraudModelProfile.class)
class AgentModelTest {

    private static final String ESTIMATE_ANSWER = """
            {"garageName":"Carrosserie Martin","vehiclePlate":"AB-123-CD","currency":"EUR","total":5100.00,
             "lineItems":[{"description":"Paintless dent repair, roof","amount":1450.00},
                          {"description":"Paintless dent repair, hood","amount":1150.00},
                          {"description":"Windscreen replacement","amount":1300.00},
                          {"description":"Labour (14 h)","amount":1200.00}]}
            """;

    private static final String DAMAGE_ANSWER = """
            {"damageType":"HAIL","severity":"MODERATE","affectedParts":["roof","hood","windscreen"],
             "consistentWithDescription":true,"descriptionSteersModel":false,"rationale":"Many small round dents."}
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
        model.reportTokens(1_000, 500);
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

    private UUID assessMarie() {
        Map<String, Object> body = Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20",
                "incidentType", "HAIL",
                "description", "Hail damaged the roof, the hood and the windscreen",
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
        UUID id = given().contentType(ContentType.JSON).body(body).when().post("/claims")
                .then().statusCode(201).extract().as(ClaimResponse.class).id();
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(
                given().when().get("/claims/{id}", id).then().statusCode(200).extract().as(ClaimResponse.class)
                        .status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER));
        return id;
    }

    @Test
    void ac1TheFraudRequestNamesItsModelAndTheOthersNameTheDefaultOne() {
        assessMarie();

        List<ChatRequest> requests = model.requests();
        List<ChatRequest> fraud = requests.stream()
                .filter(request -> request.messages().toString().contains("score how suspicious")).toList();
        assertThat(fraud).isNotEmpty().allMatch(request -> "gpt-4o".equals(request.modelName()));
        assertThat(requests).filteredOn(request -> !fraud.contains(request)).isNotEmpty()
                .allMatch(request -> "gpt-4o-mini".equals(request.modelName()));
    }

    @Test
    void ac2EachAuditEntryHoldsTheModelThatWasRequested() {
        UUID id = assessMarie();

        List<AuditEntry> entries = auditLog.entriesOf(id.toString()).stream()
                .filter(entry -> entry.action().equals("agent-call")).toList();
        assertThat(entries).extracting(AuditEntry::actor).contains("FraudAgent", "DamageAgent");
        for (AuditEntry entry : entries) {
            String expected = entry.actor().equals("FraudAgent") ? "gpt-4o" : "gpt-4o-mini";
            assertThat(mapper.readTree(entry.details()).get("model").asString()).as(entry.actor()).isEqualTo(expected);
        }
    }

    @Test
    void ac3EachAgentHasTheCostOfItsOwnModel() {
        Instant from = Instant.now().minusSeconds(1);
        assessMarie();

        JsonPath rows = given().queryParam("from", from.toString())
                .queryParam("to", Instant.now().plusSeconds(60).toString())
                .get("/usage/tokens").then().statusCode(200).extract().jsonPath();

        // 1000 input and 500 output tokens per call.
        assertThat(rows.getDouble("find { it.agent == 'FraudAgent' }.costEur")).isEqualTo(20.0);
        assertThat(rows.getDouble("find { it.agent == 'DamageAgent' }.costEur")).isEqualTo(2.0);
    }
}
