package org.acme.claims.assessment;

import org.acme.llm.StubChatModel;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.langchain4j.model.chat.request.ChatRequest;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.audit.AuditLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * A claim with a health term: the audit entry is redacted, the stored claim is not.
 */
@QuarkusTest
class DamageAuditHealthTermStoredClaimTest {

    private static final String DESCRIPTION = "Hail damaged the roof and I have a sore neck";

    private static final String ESTIMATE_ANSWER = """
            {"garageName":"Carrosserie Martin","vehiclePlate":"AB-123-CD","currency":"EUR","total":1450.00,
             "lineItems":[{"description":"Paintless dent repair, roof","amount":1450.00}]}
            """;

    private static final String DAMAGE_ANSWER = """
            {"damageType":"HAIL","severity":"MODERATE","affectedParts":["roof"],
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
        model.answerWith((ChatRequest request) -> {
            String prompt = request.messages().toString();
            if (prompt.contains("Extract the data of the garage estimate")) {
                return ESTIMATE_ANSWER;
            }
            if (prompt.contains("attached photos")) {
                return DAMAGE_ANSWER;
            }
            if (prompt.contains("score how suspicious")) {
                return FRAUD_ANSWER;
            }
            return CUSTOMER_ANSWER;
        });
    }

    @AfterEach
    void resetModel() {
        model.reset();
    }

    @Test
    void ac3TheStoredDescriptionIsTheOriginalTextAndTheAuditEntryIsRedacted() {
        Map<String, Object> body = Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20",
                "incidentType", "HAIL",
                "description", DESCRIPTION,
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
        UUID id = given().contentType(ContentType.JSON).body(body).when().post("/claims")
                .then().statusCode(201).extract().as(ClaimResponse.class).id();
        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(100)).untilAsserted(() ->
                assertThat(read(id).status()).isIn(ClaimStatus.AWAITING_ADJUSTER, ClaimStatus.ASSESSMENT_FAILED));

        assertThat(read(id).description()).isEqualTo(DESCRIPTION);
        String details = auditLog.entriesOf(id.toString()).stream()
                .filter(entry -> entry.actor().equals("DamageAgent")).findFirst().orElseThrow().details();
        assertThat(mapper.readTree(details).get("input").get("description").asString())
                .isEqualTo("Hail damaged the roof and I have a sore [redacted-1]");
        assertThat(details).doesNotContain("neck");
        assertThat(model.messages().toString()).doesNotContain("neck");
    }

    private static ClaimResponse read(UUID id) {
        return given().when().get("/claims/{id}", id).then().statusCode(200).extract().as(ClaimResponse.class);
    }
}
