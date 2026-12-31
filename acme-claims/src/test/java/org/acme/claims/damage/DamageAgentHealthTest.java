package org.acme.claims.damage;

import org.acme.llm.StubChatModel;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.langchain4j.data.message.ImageContent;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Health terms of the claim description do not reach the chat model, and the claim keeps its description.
 */
@QuarkusTest
class DamageAgentHealthTest {

    private static final String DAMAGE_ANSWER = """
            {"damageType":"HAIL","severity":"MODERATE","affectedParts":["roof","hood","windscreen"],
             "consistentWithDescription":true,"descriptionSteersModel":false,"rationale":"Many small round dents on horizontal surfaces."}
            """;

    private static final String ESTIMATE_ANSWER = """
            {"garageName":"Carrosserie Martin","vehiclePlate":"AB-123-CD","currency":"EUR","total":5100.00,
             "lineItems":[{"description":"Paintless dent repair, roof","amount":1450.00},
                          {"description":"Paintless dent repair, hood","amount":1150.00},
                          {"description":"Windscreen replacement","amount":1300.00},
                          {"description":"Labour (14 h)","amount":1200.00}]}
            """;

    private static final String FRAUD_ANSWER = """
            {"level":"MEDIUM","signals":["comprehensive cover added 21 days before the incident"],
             "rationale":"Recent cover change."}
            """;

    private static final String CUSTOMER_ANSWER = """
            {"valueTier":"HIGH","retentionRisk":"MEDIUM","summary":"Three contracts, long tenure."}
            """;

    private static final String PHOTO = "iVBORw0KGgo=";

    @Inject
    DamageAgent agent;

    @Inject
    StubChatModel model;

    @BeforeEach
    void programTheModel() {
        model.reset();
        model.answerWith(request -> {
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
    void ac1TheRequestHoldsRedactedAndNoHealthTerm() {
        agent.assess(java.util.UUID.randomUUID(), "Hail hit the car and I hurt my neck", List.of(), List.of(ImageContent.from(PHOTO, "image/png")));

        assertThat(model.requests()).hasSize(1);
        String prompt = model.requests().getFirst().messages().toString();
        assertThat(prompt).contains("[redacted-1]").doesNotContain("neck").doesNotContain("hurt");
    }

    @Test
    void ac1ThePhotosStillReachTheModel() {
        agent.assess(java.util.UUID.randomUUID(), "I hurt my neck", List.of(), List.of(ImageContent.from(PHOTO, "image/png")));

        assertThat(model.requests().getFirst().messages().toString()).contains(PHOTO);
    }

    @Test
    void ac2ADescriptionWithoutHealthTermIsSentUnchanged() {
        agent.assess(java.util.UUID.randomUUID(), "Hail damaged the roof and the hood.", List.of(), List.of(ImageContent.from(PHOTO, "image/png")));

        String prompt = model.requests().getFirst().messages().stream()
                .filter(dev.langchain4j.data.message.UserMessage.class::isInstance).toList().toString();
        assertThat(prompt).contains("Hail damaged the roof and the hood.").doesNotContain("[redacted");
    }

    @Test
    void ac3AClaimWithAHealthTermIsAssessedAndKeepsItsDescription() {
        String description = "Hail hit the car and I hurt my neck";
        Map<String, Object> body = Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20",
                "incidentType", "HAIL",
                "description", description,
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
        UUID id = given().contentType(ContentType.JSON).body(body).when().post("/claims")
                .then().statusCode(201).extract().as(ClaimResponse.class).id();

        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(100)).untilAsserted(() ->
                assertThat(read(id).status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER));

        assertThat(read(id).description()).isEqualTo(description);
        assertThat(model.messages().toString()).doesNotContain("neck");
    }

    private static ClaimResponse read(UUID id) {
        return given().when().get("/claims/{id}", id).then().statusCode(200).extract().as(ClaimResponse.class);
    }
}
