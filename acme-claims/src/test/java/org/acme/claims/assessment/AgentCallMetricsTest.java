package org.acme.claims.assessment;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.llm.LlmConfig;
import org.acme.llm.StubChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.langchain4j.model.chat.request.ChatRequest;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;

/**
 * Agent calls on a stub chat model: the tokens and the duration in the Micrometer registry (ADR 0016).
 */
@QuarkusTest
class AgentCallMetricsTest {

    private static final String ESTIMATE_ANSWER = """
            {"garageName":"Carrosserie Martin","vehiclePlate":"AB-123-CD","currency":"EUR","total":5100.00,
             "lineItems":[{"description":"Paintless dent repair, roof","amount":1450.00},
                          {"description":"Labour (14 h)","amount":3650.00}]}
            """;
    private static final String DAMAGE_ANSWER = """
            {"damageType":"HAIL","severity":"MODERATE","affectedParts":["roof"],
             "consistentWithDescription":true,"descriptionSteersModel":false,"rationale":"Round dents."}
            """;
    private static final String FRAUD_ANSWER = """
            {"level":"MEDIUM","signals":["cover added recently"],"rationale":"Recent cover change."}
            """;
    private static final String CUSTOMER_ANSWER = """
            {"valueTier":"HIGH","retentionRisk":"MEDIUM","summary":"Long tenure."}
            """;

    @Inject
    StubChatModel model;
    @Inject
    SimpleMeterRegistry registry;
    @Inject
    LlmConfig config;

    private String modelName() {
        return config.modelName();
    }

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
        return CUSTOMER_ANSWER;
    }

    private double tokens(String type) {
        return registry.find("acme.agent.call.tokens").tag("model", modelName()).tag("type", type).counters()
                .stream().mapToDouble(c -> c.count()).sum();
    }

    private long calls() {
        return registry.find("acme.agent.call.duration").tag("model", modelName()).timers().stream()
                .mapToLong(Timer::count).sum();
    }

    private void registerMarie() {
        Map<String, Object> body = Map.of("policyNumber", "CAR-2024-0042", "incidentDate", "2026-11-20",
                "incidentType", "HAIL", "description", "Hail damaged the roof",
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
        UUID id = given().contentType(ContentType.JSON).body(body).when().post("/claims").then().statusCode(201)
                .extract().as(ClaimResponse.class).id();
        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(100)).untilAsserted(
                () -> assertThat(given().when().get("/claims/{id}", id).then().statusCode(200).extract()
                        .as(ClaimResponse.class).status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER));
    }

    @Test
    void ac1TheRegistryHoldsTheInputAndOutputTokensTaggedWithTheModel() {
        model.reportTokens(100, 20);
        double inputBefore = tokens("input");
        double outputBefore = tokens("output");

        registerMarie();

        assertThat(tokens("input") - inputBefore).isEqualTo(400);
        assertThat(tokens("output") - outputBefore).isEqualTo(80);
    }

    @Test
    void ac2TheRegistryHoldsTheDurationTaggedWithTheModel() {
        model.reportTokens(100, 20);
        long before = calls();

        registerMarie();

        assertThat(calls() - before).isEqualTo(4);
        assertThat(registry.find("acme.agent.call.duration").tag("model", modelName()).timers())
                .allSatisfy(t -> assertThat(t.totalTime(java.util.concurrent.TimeUnit.NANOSECONDS)).isPositive());
    }

    @Test
    void ac3AFailedCallRecordsItsDurationAndNoTokens() {
        model.fail();
        double inputBefore = tokens("input");
        long before = calls();

        Map<String, Object> body = Map.of("policyNumber", "CAR-2024-0042", "incidentDate", "2026-11-20",
                "incidentType", "HAIL", "description", "Hail damaged the roof",
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001"));
        given().contentType(ContentType.JSON).body(body).when().post("/claims").then().statusCode(201);

        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(100))
                .untilAsserted(() -> assertThat(calls()).isGreaterThan(before));
        assertThat(tokens("input")).isEqualTo(inputBefore);
        assertThat(registry.find("acme.agent.call.duration").tag("outcome", "failure").meters())
                .extracting(Meter::getId).isNotEmpty();
    }
}
