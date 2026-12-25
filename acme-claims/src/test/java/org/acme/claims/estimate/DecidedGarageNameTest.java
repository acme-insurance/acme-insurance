package org.acme.claims.estimate;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import dev.langchain4j.model.chat.request.ChatRequest;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.DecidedClaimsSummaryResponse;
import org.acme.claims.ClaimCleanup;
import org.acme.claims.llm.StubChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Two claims on the sample estimate, for which the model gives two forms of the garage name, end in one summary.
 */
@QuarkusTest
class DecidedGarageNameTest {

    private static final String ESTIMATE_ANSWER = """
            {"garageName":"%s","vehiclePlate":"AB-123-CD","currency":"EUR","total":5100.00,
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

    private final AtomicReference<String> garage = new AtomicReference<>();

    @Inject
    StubChatModel model;

    @BeforeEach
    void programTheModel() {
        ClaimCleanup.deleteAll();
        model.reset();
        model.answerWith((ChatRequest request) -> answerFor(request.messages().toString()));
    }

    @AfterEach
    void cleanUp() {
        model.reset();
        ClaimCleanup.deleteAll();
    }

    private String answerFor(String prompt) {
        if (prompt.contains("Extract the data of the garage estimate")) {
            return ESTIMATE_ANSWER.formatted(garage.get());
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

    private UUID decidedClaim(String answeredGarage) {
        garage.set(answeredGarage);
        UUID id = given().contentType(ContentType.JSON).body(Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20",
                "incidentType", "HAIL",
                "description", "Hail damaged the roof, the hood and the windscreen",
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003")))
                .when().post("/claims").then().statusCode(201).extract().as(ClaimResponse.class).id();
        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(100)).untilAsserted(() ->
                assertThat(given().when().get("/claims/{id}", id).then().statusCode(200).extract()
                        .as(ClaimResponse.class).status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER));
        given().contentType(ContentType.JSON).body(Map.of("outcome", "APPROVED", "amount", "4800.00",
                "adjuster", "j.dupont", "rationale", "The repair estimate is fair."))
                .when().post("/claims/{id}/decision", id).then().statusCode(200);
        return id;
    }

    @Test
    void ac4BothFormsOfTheNameLandInTheSameSummary() {
        UUID shortForm = decidedClaim("CARROSSERIE MARTIN");
        UUID whole = decidedClaim("CARROSSERIE MARTIN - Lyon");

        DecidedClaimsSummaryResponse summary = given()
                .queryParam("garage", "Carrosserie Martin - Lyon").queryParam("incidentType", "HAIL")
                .when().get("/claims/decided").then().statusCode(200).extract()
                .as(DecidedClaimsSummaryResponse.class);

        assertThat(summary.claimIds()).containsExactlyInAnyOrder(shortForm, whole);
    }
}
