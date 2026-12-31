package org.acme.claims.assessment;

import org.acme.llm.StubChatModel;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import dev.langchain4j.model.chat.request.ChatRequest;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.claims.AssessmentSteps;
import org.acme.claims.estimate.EstimateExtractor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Marie's claim through the real estimate agent on a stub chat model: the audit entry of the estimate call.
 */
@QuarkusTest
class EstimateAuditTest {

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
    EstimateExtractor extractor;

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

    private AuditEntry onlyEstimateEntry(UUID id) {
        List<AuditEntry> entries = auditLog.entriesOf(id.toString()).stream()
                .filter(entry -> entry.actor().equals("EstimateAgent")).toList();
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().action()).isEqualTo("agent-call");
        return entries.getFirst();
    }

    @Test
    void ac1MarieClaimHasAnEstimateAgentEntryWithModelNameAndPromptVersion() {
        UUID id = registerMarie();
        awaitEnd(id);

        JsonNode details = mapper.readTree(onlyEstimateEntry(id).details());

        assertThat(details.get("model").asString()).isNotBlank();
        assertThat(details.get("promptVersion").asString()).isNotBlank();
    }

    @Test
    void ac1TheEntryHoldsTheAnswerOfTheAgentAndTheProposalKeepsItsRationale() {
        UUID id = registerMarie();
        ClaimResponse claim = awaitEnd(id);

        JsonNode details = mapper.readTree(onlyEstimateEntry(id).details());

        JsonNode expected = mapper.readTree(ESTIMATE_ANSWER);
        JsonNode output = details.get("output");
        assertThat(output.get("garageName")).isEqualTo(expected.get("garageName"));
        assertThat(output.get("total")).isEqualTo(expected.get("total"));
        assertThat(output.get("lineItems")).isEqualTo(expected.get("lineItems"));
        assertThat(details.get("output").has("rationale")).isFalse();
        assertThat(claim.proposal().estimate().rationale()).isEqualTo("Extracted 4 line items from the garage "
                + "estimate, total 5100.00 EUR, consistent with the sum of the lines.");
        assertThat(claim.proposal().estimate().garageName()).isEqualTo("CARROSSERIE MARTIN - Lyon");
    }

    private static Stream<Arguments> invalidAnswers() {
        return Stream.of(
                Arguments.of("Carrosserie Martin", "  "),
                Arguments.of("AB-123-CD", "  "),
                Arguments.of("\"EUR\"", "\"\""),
                Arguments.of("\"total\":5100.00,", ""),
                Arguments.of("\"amount\":1450.00", "\"amount\":null"));
    }

    @ParameterizedTest
    @MethodSource("invalidAnswers")
    void ac1AnInvalidAnswerIsFollowedByAValidAnswerAndTheValidAnswerIsUsed(String target, String replacement) {
        AtomicInteger estimateCalls = new AtomicInteger();
        model.answerWith((ChatRequest request) -> {
            String prompt = request.messages().toString();
            if (prompt.contains("Extract the data of the garage estimate")
                    && estimateCalls.incrementAndGet() == 1) {
                return ESTIMATE_ANSWER.replace(target, replacement);
            }
            return answerFor(prompt);
        });
        UUID id = registerMarie();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        assertThat(claim.proposal().estimate().garageName()).isEqualTo("CARROSSERIE MARTIN - Lyon");
        assertThat(mapper.readTree(onlyEstimateEntry(id).details()).get("output").get("garageName").asString())
                .isEqualTo("Carrosserie Martin");
    }

    @Test
    void ac3AModelThatFailsFailsTheClaimAtTheEstimateStepWithTheSameReason() {
        model.answerWith(() -> {
            throw new IllegalStateException("secret-model-message");
        });
        UUID id = registerMarie();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failure().step()).isEqualTo("estimate");
        assertThat(claim.failure().reason()).isEqualTo(AssessmentSteps.reason("estimate"));
        AuditEntry entry = onlyEstimateEntry(id);
        assertThat(mapper.readTree(entry.details()).get("output").get("failed").asString()).isNotBlank();
        assertThat(entry.details()).doesNotContain("secret-model-message");
    }

    @Test
    void ac4AHealthTermOfTheEstimateIsRedactedInTheEntryAndInTheRequest() {
        UUID id = UUID.randomUUID();

        extractor.extract(id, "CARROSSERIE MARTIN - Lyon\nSeat cleaning, I have a sore neck 80.00\n"
                + "TOTAL: 5,100.00 EUR");

        String details = onlyEstimateEntry(id).details();
        assertThat(mapper.readTree(details).get("input").asString()).contains("a sore [redacted-1] 80.00");
        assertThat(details).doesNotContain("neck");
        assertThat(model.messages()).noneMatch(message -> message.contains("neck"));
    }
}
