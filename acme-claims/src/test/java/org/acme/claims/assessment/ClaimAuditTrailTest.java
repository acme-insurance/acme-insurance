package org.acme.claims.assessment;

import org.acme.llm.StubChatModel;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.langchain4j.model.chat.request.ChatRequest;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.AuditEntryResponse;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.audit.AuditEntryEntity;
import org.acme.claims.ClaimEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Reading the audit trail of Marie's claim over REST, with the agents on a stub chat model.
 */
@QuarkusTest
class ClaimAuditTrailTest {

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

    private static final String LIFE_MEDICAL_NOTES = "TEST DATA: treated hypertension, non-smoker";

    @Inject
    StubChatModel model;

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

    private static UUID registeredWithoutAssessment() {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.now();
            claim.incidentDate = LocalDate.of(2026, 11, 20);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof, the hood and the windscreen";
            claim.documentIds = new ArrayList<>(List.of("DOC-EST-1001"));
            claim.status = ClaimStatus.REGISTERED;
            claim.persist();
            return claim.id;
        });
    }

    private static List<AuditEntryResponse> trail(UUID id) {
        return given().when().get("/claims/{id}/audit", id).then().statusCode(200).extract().jsonPath()
                .getList(".", AuditEntryResponse.class);
    }

    @Test
    void ac5EachEntryShowsThePersonAndTheWorkload() {
        UUID id = registerMarie();
        awaitEnd(id);

        List<AuditEntryResponse> entries = trail(id);

        assertThat(entries).isNotEmpty();
        assertThat(entries).allSatisfy(entry -> {
            assertThat(entry.workload()).isEqualTo("acme-claims");
            assertThat(entry.onBehalfOf()).isNull();
        });
    }

    @Test
    void onBehalfOfAc4WithSecurityOffNoEntryHasAPersonAndTheSentAdjusterIsKept() {
        UUID id = registerMarie();
        awaitEnd(id);
        given().contentType(ContentType.JSON).body(Map.of("outcome", "APPROVED", "amount", "4800.00",
                "adjuster", "j.dupont", "rationale", "The repair estimate is fair.")).when()
                .post("/claims/{id}/decision", id).then().statusCode(200);

        List<AuditEntryResponse> entries = trail(id);

        assertThat(entries).isNotEmpty().allSatisfy(entry -> assertThat(entry.onBehalfOf()).isNull());
        assertThat(entries.getLast().actor()).isEqualTo("j.dupont");
        assertThat(QuarkusTransaction.requiringNew().call(() -> ClaimEntity.<ClaimEntity>findById(id).registeredBy))
                .isNull();
        assertThat(read(id).decision().adjuster()).isEqualTo("j.dupont");
    }

    @Test
    void ac1TheTrailListsAgentsCoverageRoutingAndDecisionInRecordingOrder() {
        UUID id = registerMarie();
        awaitEnd(id);
        given().contentType(ContentType.JSON).body(Map.of("outcome", "APPROVED", "amount", "4800.00",
                "adjuster", "j.dupont", "rationale", "The repair estimate is fair.")).when()
                .post("/claims/{id}/decision", id).then().statusCode(200);

        List<AuditEntryResponse> entries = trail(id);

        List<String> actors = entries.stream().map(AuditEntryResponse::actor).toList();
        assertThat(entries).hasSize(7);
        assertThat(actors.subList(0, 3)).containsExactly("EstimateAgent", "DamageAgent", "CoverageChecker");
        assertThat(actors.subList(3, 5)).containsExactlyInAnyOrder("FraudAgent", "CustomerViewAgent");
        assertThat(entries.stream().map(AuditEntryResponse::action).toList().subList(5, 7))
                .containsExactly("routing", "decision");
        assertThat(entries.get(2).action()).isEqualTo("coverage");
        assertThat(actors.get(6)).isEqualTo("j.dupont");
        assertThat(entries).allSatisfy(entry -> {
            assertThat(entry.actor()).isNotBlank();
            assertThat(entry.action()).isNotBlank();
            assertThat(entry.details()).isNotBlank();
            assertThat(entry.recordedAt()).isNotNull();
        });
        assertThat(entries.stream().map(AuditEntryResponse::recordedAt).toList()).isSorted();
    }

    @Test
    void changedAc1UnchangedEntriesAreNotMarked() {
        UUID id = registerMarie();
        awaitEnd(id);

        List<AuditEntryResponse> entries = trail(id);

        assertThat(entries).isNotEmpty().noneMatch(AuditEntryResponse::changed);
    }

    @Test
    void changedAc2TheChangedSecondEntryIsMarkedAndAllEntriesAreReturned() {
        UUID id = registerMarie();
        awaitEnd(id);
        int count = trail(id).size();
        QuarkusTransaction.requiringNew().run(
                () -> AuditEntryEntity.listBySubject(id.toString()).get(1).details = "{\"changed\":true}");

        List<AuditEntryResponse> entries = trail(id);

        assertThat(entries).hasSize(count);
        assertThat(entries).extracting(AuditEntryResponse::changed)
                .containsExactlyElementsOf(java.util.stream.IntStream.range(0, count).mapToObj(i -> i == 1).toList());
    }

    @Test
    void changedAc3EntriesWithoutHashAreNotMarked() {
        UUID id = registeredWithoutAssessment();
        QuarkusTransaction.requiringNew().run(() -> {
            for (String action : List.of("first", "second")) {
                AuditEntryEntity legacy = new AuditEntryEntity();
                legacy.subject = id.toString();
                legacy.actor = "FraudAgent";
                legacy.action = action;
                legacy.details = "{}";
                legacy.recordedAt = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
                legacy.persist();
            }
        });

        List<AuditEntryResponse> entries = trail(id);

        assertThat(entries).hasSize(2).noneMatch(AuditEntryResponse::changed);
    }

    @Test
    void ac2AnUnknownClaimIsNotFound() {
        given().when().get("/claims/{id}/audit", UUID.randomUUID()).then().statusCode(404);
    }

    @Test
    void ac3AClaimNotAssessedYetHasAnEmptyTrail() {
        UUID id = registeredWithoutAssessment();

        assertThat(trail(id)).isEmpty();
    }

    @Test
    void ac4TheBodyDoesNotContainTheMedicalNotesOfTheLifePolicy() {
        UUID id = registerMarie();
        awaitEnd(id);

        String body = given().when().get("/claims/{id}/audit", id).then().statusCode(200).extract().asString();

        assertThat(body).isNotBlank().doesNotContain(LIFE_MEDICAL_NOTES).doesNotContain("medicalNotes");
    }
}
