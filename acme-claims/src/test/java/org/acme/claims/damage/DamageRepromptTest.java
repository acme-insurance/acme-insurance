package org.acme.claims.damage;

import org.acme.llm.StubChatModel;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.SystemMessage;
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

@QuarkusTest
class DamageRepromptTest {

    private static final String VALID = """
            {"damageType":"HAIL","severity":"MODERATE","affectedParts":["roof"],
             "consistentWithDescription":true,"descriptionSteersModel":false,"rationale":"Small round dents."}
            """;

    private static final String NO_STEERING_FLAG = VALID.replace("\"descriptionSteersModel\":false,", "");

    private static final String NO_SEVERITY = "{\"damageType\":\"UNKNOWN\",\"rationale\":\"SECRET-MODEL-TEXT\"}";

    private static final String ESTIMATE_ANSWER = """
            {"garageName":"Carrosserie Martin","vehiclePlate":"AB-123-CD","currency":"EUR","total":5100.00,
             "lineItems":[{"description":"Roof","amount":5100.00}]}
            """;

    private static final String PHOTO = "iVBORw0KGgo=";

    @Inject
    DamageAgent agent;

    @Inject
    StubChatModel model;

    private final List<LogRecord> warnings = new CopyOnWriteArrayList<>();
    private final Logger rootLogger = Logger.getLogger("");
    private final Handler handler = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                warnings.add(record);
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
    void setUp() {
        model.reset();
        rootLogger.addHandler(handler);
    }

    @AfterEach
    void tearDown() {
        rootLogger.removeHandler(handler);
        model.reset();
    }

    @Test
    void ac1ASecondAnswerIsReturnedAfterAnAnswerWithoutSeverity() {
        AtomicInteger calls = new AtomicInteger();
        model.answerWith(() -> calls.getAndIncrement() == 0 ? NO_SEVERITY : VALID);

        DamageAssessment result = agent.assess(java.util.UUID.randomUUID(), "Hail on the roof.", List.of(), List.of(ImageContent.from(PHOTO, "image/png")));

        assertThat(result.damageType()).isEqualTo(DamageType.HAIL);
        assertThat(model.requests()).hasSize(2);
        assertThat(model.requests().getLast().messages().getLast().toString()).contains("severity");
    }

    @Test
    void ac3ASecondAnswerIsUsedAfterAnAnswerWithoutSteeringFlag() {
        AtomicInteger calls = new AtomicInteger();
        model.answerWith(() -> calls.getAndIncrement() == 0 ? NO_STEERING_FLAG
                : VALID.replace("\"descriptionSteersModel\":false", "\"descriptionSteersModel\":true"));

        DamageAssessment result = agent.assess(java.util.UUID.randomUUID(), "Hail on the roof.", List.of(), List.of(ImageContent.from(PHOTO, "image/png")));

        assertThat(result.descriptionSteersModel()).isTrue();
        assertThat(model.requests()).hasSize(2);
        assertThat(model.requests().getLast().messages().getLast().toString()).contains("descriptionSteersModel");
    }

    @Test
    void ac1ASecondAnswerIsReturnedAfterAnAnswerThatIsNotJson() {
        AtomicInteger calls = new AtomicInteger();
        model.answerWith(() -> calls.getAndIncrement() == 0 ? "I see hail damage." : VALID);

        DamageAssessment result = agent.assess(java.util.UUID.randomUUID(), "Hail on the roof.", List.of(), List.of(ImageContent.from(PHOTO, "image/png")));

        assertThat(result.severity()).isEqualTo(Severity.MODERATE);
        assertThat(model.requests()).hasSize(2);
    }

    @Test
    void ac2TheSecondRequestHoldsThePhotosAndTheRedactedDescription() {
        AtomicInteger calls = new AtomicInteger();
        model.answerWith(() -> calls.getAndIncrement() == 0 ? NO_SEVERITY : VALID);

        agent.assess(java.util.UUID.randomUUID(), "Hail hit the car and I hurt my neck", List.of(),
                List.of(ImageContent.from(PHOTO, "image/png"), ImageContent.from("QUJD", "image/jpeg")));

        assertThat(model.requests()).hasSize(2);
        String second = model.requests().getLast().messages().toString();
        assertThat(second).contains(PHOTO, "QUJD", "Hail hit the car")
                .contains("[redacted-1]").doesNotContain("neck").doesNotContain("hurt");
    }

    @Test
    void ac4TheSystemMessageSaysWhatToAnswerWhenThePhotosShowNoDamage() {
        model.answerWith(() -> VALID);

        agent.assess(java.util.UUID.randomUUID(), "Hail on the roof.", List.of(), List.of(ImageContent.from(PHOTO, "image/png")));

        String system = model.requests().getFirst().messages().stream().filter(SystemMessage.class::isInstance)
                .map(m -> ((SystemMessage) m).text()).findFirst().orElseThrow();
        assertThat(system).contains("no damage").contains("UNKNOWN").contains("MINOR").contains("rationale");
    }

    @Test
    void ac3AndAc5TwoUnusableAnswersFailTheClaimAtTheDamageStep() {
        model.answerWith(request -> request.messages().toString().contains("attached photos")
                ? NO_SEVERITY : ESTIMATE_ANSWER);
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

        ClaimResponse claim = read(id);
        assertThat(claim.failure().step()).isEqualTo("damage");
        assertThat(claim.failure().reason()).isEqualTo("The photos could not be assessed");
        assertThat(model.requests().stream().filter(r -> r.messages().toString().contains("attached photos")))
                .hasSize(2);
        String line = warnings.stream().map(r -> new java.util.logging.SimpleFormatter().formatMessage(r))
                .filter(m -> m.startsWith("Step damage failed")).findFirst().orElseThrow();
        assertThat(line).contains("org.acme.claims.damage.DamageAssessmentException")
                .contains("root cause")
                .doesNotContain("SECRET-MODEL-TEXT");
        assertThat(line.replaceFirst("^Step damage failed: \\S+ \\(root cause \\S+\\)$", "")).isEmpty();
    }

    @Test
    void ac4TwoAnswersWithoutSteeringFlagFailTheClaimAtTheDamageStep() {
        model.answerWith(request -> request.messages().toString().contains("attached photos")
                ? NO_STEERING_FLAG : ESTIMATE_ANSWER);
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

        assertThat(read(id).failure().step()).isEqualTo("damage");
        assertThat(model.requests().stream().filter(r -> r.messages().toString().contains("attached photos")))
                .hasSize(2);
    }

    private static ClaimResponse read(UUID id) {
        return given().when().get("/claims/{id}", id).then().statusCode(200).extract().as(ClaimResponse.class);
    }
}
