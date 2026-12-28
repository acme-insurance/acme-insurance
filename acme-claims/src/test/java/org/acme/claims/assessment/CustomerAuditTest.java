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
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.api.claims.RetentionRisk;
import org.acme.api.claims.ValueTier;
import org.acme.claims.customerview.CustomerFacts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Marie's claim through the real estimate agent on a stub chat model: the audit entry of the customer view call.
 */
@QuarkusTest
class CustomerAuditTest {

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

    private AuditEntry onlyCustomerEntry(UUID id) {
        List<AuditEntry> entries = auditLog.entriesOf(id.toString()).stream()
                .filter(entry -> entry.actor().equals("CustomerViewAgent")).toList();
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().action()).isEqualTo("agent-call");
        return entries.getFirst();
    }

    @Test
    void ac1MarieClaimHasACustomerViewAgentEntryWithModelNameAndPromptVersion() {
        UUID id = registerMarie();
        awaitEnd(id);

        JsonNode details = mapper.readTree(onlyCustomerEntry(id).details());

        assertThat(details.get("model").asString()).isNotBlank();
        assertThat(details.get("promptVersion").asString()).isNotBlank();
    }

    @Test
    void ac1TheEntryHoldsTheAnswerOfTheAgentAndTheProposalIsTheSame() {
        UUID id = registerMarie();
        ClaimResponse claim = awaitEnd(id);

        JsonNode details = mapper.readTree(onlyCustomerEntry(id).details());

        CustomerFacts sent = mapper.treeToValue(details.get("input"), CustomerFacts.class);
        assertThat(sent.policies()).hasSize(3);
        assertThat(model.messages()).anyMatch(message -> message.contains("Tenure: " + sent.tenureYears() + " years"));
        assertThat(details.get("output")).isEqualTo(mapper.readTree(CUSTOMER_ANSWER));
        assertThat(claim.proposal().customer().valueTier()).isEqualTo(ValueTier.HIGH);
        assertThat(claim.proposal().customer().retentionRisk()).isEqualTo(RetentionRisk.MEDIUM);
        assertThat(claim.proposal().customer().summary()).isEqualTo("Three contracts, long tenure.");
    }

    @Test
    void ac3ACustomerViewCallThatThrowsFailsTheClaimAndTheEntryHoldsTheFixedReason() {
        model.answerWith((ChatRequest request) -> {
            String prompt = request.messages().toString();
            if (prompt.contains("what a customer is worth")) {
                throw new IllegalStateException("secret-model-message");
            }
            return answerFor(prompt);
        });
        UUID id = registerMarie();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        AuditEntry entry = onlyCustomerEntry(id);
        assertThat(mapper.readTree(entry.details()).get("output").get("failed").asString())
                .isEqualTo("The model call failed or timed out");
        assertThat(entry.details()).doesNotContain("secret-model-message");
    }

    @Test
    void ac3TheCustomerEntryHoldsNoMedicalNoteAndNoName() {
        UUID id = registerMarie();
        awaitEnd(id);

        String details = onlyCustomerEntry(id).details();

        assertThat(details).doesNotContain("hypertension").doesNotContain("medicalNotes")
                .doesNotContain("Marie").doesNotContain("Laurent");
    }

    @Test
    void ac5NoEntryHoldsTheMedicalNotesAndTheAgentEntriesAreInCallOrder() {
        UUID id = registerMarie();
        awaitEnd(id);

        List<AuditEntry> entries = auditLog.entriesOf(id.toString());

        assertThat(entries).noneMatch(entry -> entry.details().contains("hypertension")
                || entry.details().contains("medicalNotes"));
        assertThat(entries.stream().map(AuditEntry::actor).toList())
                .containsSubsequence("EstimateAgent", "DamageAgent", "FraudAgent", "CustomerViewAgent");
        assertThat(entries.stream().filter(entry -> entry.action().equals("agent-call")).map(AuditEntry::actor))
                .containsExactly("EstimateAgent", "DamageAgent", "FraudAgent", "CustomerViewAgent");
    }
}
