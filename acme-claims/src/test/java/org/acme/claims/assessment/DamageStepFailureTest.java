package org.acme.claims.assessment;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import dev.langchain4j.model.chat.request.ChatRequest;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.claims.llm.ShortLlmTimeoutProfile;
import org.acme.claims.llm.StubChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * A damage step that fails: the claim, the number of model calls and the log line.
 */
@QuarkusTest
@TestProfile(ShortLlmTimeoutProfile.class)
class DamageStepFailureTest {

    private static final String ESTIMATE_ANSWER = """
            {"garageName":"Carrosserie Martin","vehiclePlate":"AB-123-CD","currency":"EUR","total":100.00,
             "lineItems":[{"description":"Roof","amount":100.00}]}
            """;

    private static final String SECRET = "secret-text-of-the-model";

    @Inject
    StubChatModel model;

    private final List<String> warnings = new CopyOnWriteArrayList<>();

    private final Logger rootLogger = Logger.getLogger("");

    private final Handler handler = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                warnings.add(new SimpleFormatter().formatMessage(record));
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };

    @BeforeEach
    void listenToTheLog() {
        model.reset();
        rootLogger.addHandler(handler);
    }

    @AfterEach
    void restore() {
        rootLogger.removeHandler(handler);
        model.reset();
    }

    private static UUID register() {
        Map<String, Object> body = Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20",
                "incidentType", "HAIL",
                "description", "Hail damaged the roof, the hood and the windscreen",
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
        return given().contentType(ContentType.JSON).body(body).when().post("/claims")
                .then().statusCode(201).extract().as(ClaimResponse.class).id();
    }

    private static ClaimResponse read(UUID id) {
        return given().when().get("/claims/{id}", id).then().statusCode(200).extract().as(ClaimResponse.class);
    }

    private static boolean isDamagePrompt(ChatRequest request) {
        return request.messages().toString().contains("attached photos");
    }

    private ClaimResponse failedClaim() {
        UUID id = register();
        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(100)).untilAsserted(() ->
                assertThat(read(id).status()).isEqualTo(ClaimStatus.ASSESSMENT_FAILED));
        return read(id);
    }

    @Test
    void ac3TwoUnusableDamageAnswersFailTheClaimAtTheDamageStepAfterTwoModelCalls() {
        model.answerWith((ChatRequest request) -> isDamagePrompt(request) ? "{\"type\":\"object\"}"
                : ESTIMATE_ANSWER);

        ClaimResponse claim = failedClaim();

        assertThat(claim.failure().step()).isEqualTo("damage");
        assertThat(claim.failure().reason()).isEqualTo("The photos could not be assessed");
        assertThat(model.requests().stream().filter(DamageStepFailureTest::isDamagePrompt)).hasSize(2);
    }

    @Test
    void ac5TheLogLineHoldsTheClassesOfTheExceptionAndOfItsRootCauseButNoMessage() {
        model.answerWith((ChatRequest request) -> {
            if (isDamagePrompt(request)) {
                throw new IllegalStateException(SECRET);
            }
            return ESTIMATE_ANSWER;
        });

        failedClaim();

        assertThat(warnings).filteredOn(line -> line.contains("Step damage failed")).singleElement()
                .satisfies(line -> {
                    assertThat(line).contains("org.acme.claims.damage.DamageAssessmentException");
                    assertThat(line).contains("java.lang.IllegalStateException");
                    assertThat(line).doesNotContain(SECRET);
                });
    }
}
