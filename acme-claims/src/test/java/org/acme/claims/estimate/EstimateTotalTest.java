package org.acme.claims.estimate;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.claims.llm.ShortLlmTimeoutProfile;
import org.acme.llm.StubChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The total of the model answer must be written in the estimate.
 */
@QuarkusTest
@TestProfile(ShortLlmTimeoutProfile.class)
class EstimateTotalTest {

    private static final String ANSWER = """
            {"garageName":"Carrosserie Martin","vehiclePlate":"AB-123-CD","currency":"EUR","total":%s,
             "lineItems":[{"description":"Roof","amount":1450.00},{"description":"Hood","amount":1150.00},
             {"description":"Windscreen","amount":1300.00},{"description":"Labour","amount":1200.00}]}
            """;

    @Inject
    EstimateAgent agent;

    @Inject
    StubChatModel model;

    @BeforeEach
    @AfterEach
    void reset() {
        model.reset();
    }

    private static String estimateText() throws IOException {
        try (InputStream in = EstimateTotalTest.class.getResourceAsStream("/sample/documents/DOC-EST-1001.txt")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void ac1ATotalThatIsInTheEstimateIsAcceptedAfterOneRequest() throws IOException {
        model.answerWith(() -> ANSWER.formatted("5100.00"));

        EstimateAnswer result = agent.extract(UUID.randomUUID(), estimateText());

        assertThat(result.total()).isEqualByComparingTo(new BigDecimal("5100.00"));
        assertThat(model.requests()).hasSize(1);
    }

    @Test
    void ac2ATotalThatIsNotInTheEstimateIsAskedAgain() throws IOException {
        AtomicInteger calls = new AtomicInteger();
        model.answerWith(() -> ANSWER.formatted(calls.getAndIncrement() == 0 ? "9100.00" : "5100.00"));

        EstimateAnswer result = agent.extract(UUID.randomUUID(), estimateText());

        assertThat(result.total()).isEqualByComparingTo(new BigDecimal("5100.00"));
        assertThat(model.requests()).hasSize(2);
        assertThat(model.requests().getLast().messages().getLast().toString()).contains("not in the estimate");
    }

    @Test
    void ac3ATotalThatIsNeverInTheEstimateFailsTheClaimAtTheEstimateStep() {
        model.answerWith(() -> ANSWER.formatted("9100.00"));
        Map<String, Object> body = Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20",
                "incidentType", "HAIL",
                "description", "Hail damaged the roof, the hood and the windscreen",
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
        UUID id = given().contentType(ContentType.JSON).body(body).when().post("/claims")
                .then().statusCode(201).extract().as(ClaimResponse.class).id();

        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(100)).untilAsserted(() ->
                assertThat(read(id).status()).isEqualTo(ClaimStatus.ASSESSMENT_FAILED));

        assertThat(read(id).failure().step()).isEqualTo("estimate");
        assertThat(model.requests().stream()
                .filter(r -> r.messages().toString().contains("garage estimate you are given"))).hasSize(2);
    }

    private static ClaimResponse read(UUID id) {
        return given().when().get("/claims/{id}", id).then().statusCode(200).extract().as(ClaimResponse.class);
    }
}
