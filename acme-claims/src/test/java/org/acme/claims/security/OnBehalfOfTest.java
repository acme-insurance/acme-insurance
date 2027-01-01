package org.acme.claims.security;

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
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import org.acme.api.claims.AuditEntryResponse;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.ClaimCleanup;
import org.acme.claims.ClaimEntity;
import org.acme.claims.StuckAssessmentRecovery;
import org.acme.llm.StubChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The assessment and the decision run for the signed-in person (ADR 0019), with security on and a stub chat model.
 */
@QuarkusTest
@TestProfile(ClaimsSecurityProfile.class)
class OnBehalfOfTest {

    private static final String ESTIMATE_ANSWER = """
            {"garageName":"Carrosserie Martin","vehiclePlate":"AB-123-CD","currency":"EUR","total":5100.00,
             "lineItems":[{"description":"Paintless dent repair, roof","amount":1450.00},
                          {"description":"Labour (14 h)","amount":3650.00}]}
            """;

    private static final String DAMAGE_ANSWER = """
            {"damageType":"HAIL","severity":"MODERATE","affectedParts":["roof"],
             "consistentWithDescription":true,"descriptionSteersModel":false,"rationale":"Small round dents."}
            """;

    private static final String FRAUD_ANSWER = """
            {"level":"MEDIUM","signals":["cover added recently"],"rationale":"Recent cover change."}
            """;

    private static final String CUSTOMER_ANSWER = """
            {"valueTier":"HIGH","retentionRisk":"MEDIUM","summary":"Three contracts."}
            """;

    private static final List<String> ASSESSMENT_ACTIONS = List.of("agent-call", "coverage", "routing");

    @Inject
    StubChatModel model;

    @Inject
    StuckAssessmentRecovery recovery;

    @BeforeEach
    void programTheModel() {
        ClaimCleanup.deleteAll();
        model.reset();
        model.answerWith((ChatRequest request) -> answerFor(request.messages().toString()));
    }

    @AfterEach
    void reset() {
        model.reset();
        ClaimCleanup.deleteAll();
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

    private static RequestSpecification as(String user) {
        return given().auth().preemptive().basic(user, "demo");
    }

    private static Map<String, Object> registration() {
        return Map.of("policyNumber", "CAR-2024-0042", "incidentDate", "2026-11-20", "incidentType", "HAIL",
                "description", "Hail damaged the roof",
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
    }

    private static UUID fileAsMarie() {
        return as("marie").contentType(ContentType.JSON).body(registration()).post("/claims")
                .then().statusCode(201).extract().as(ClaimResponse.class).id();
    }

    private static void awaitAssessed(UUID id) {
        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(100)).untilAsserted(() ->
                assertThat(as("dupont").get("/claims/{id}", id).then().statusCode(200).extract()
                        .as(ClaimResponse.class).status())
                        .isIn(ClaimStatus.AWAITING_ADJUSTER, ClaimStatus.ASSESSMENT_FAILED));
    }

    private static List<AuditEntryResponse> trail(UUID id) {
        return as("dupont").get("/claims/{id}/audit", id).then().statusCode(200).extract().jsonPath()
                .getList(".", AuditEntryResponse.class);
    }

    private static void assertAssessmentEntriesFor(List<AuditEntryResponse> entries, String person) {
        List<AuditEntryResponse> assessment = entries.stream()
                .filter(entry -> ASSESSMENT_ACTIONS.contains(entry.action())).toList();
        assertThat(assessment).extracting(AuditEntryResponse::action).contains("agent-call", "coverage", "routing");
        assertThat(assessment).allSatisfy(entry -> {
            assertThat(entry.onBehalfOf()).isEqualTo(person);
            assertThat(entry.workload()).isEqualTo("acme-claims");
        });
    }

    @Test
    void ac1EveryAssessmentEntryNamesMarieAndTheClaimsWorkload() {
        UUID id = fileAsMarie();
        awaitAssessed(id);

        assertAssessmentEntriesFor(trail(id), "marie");
        assertThat(QuarkusTransaction.requiringNew().call(() -> ClaimEntity.<ClaimEntity>findById(id).registeredBy))
                .isEqualTo("marie");
    }

    @Test
    void ac2TheRecoveryJobAssessesAgainForMarie() {
        UUID id = QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.now().minus(Duration.ofDays(1));
            claim.incidentDate = LocalDate.of(2026, 11, 20);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof";
            claim.documentIds = new ArrayList<>(
                    List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
            claim.status = ClaimStatus.REGISTERED;
            claim.registeredBy = "marie";
            claim.persist();
            return claim.id;
        });

        recovery.recover();
        awaitAssessed(id);

        assertAssessmentEntriesFor(trail(id), "marie");
    }

    @Test
    void ac3DupontDecidesAndTheOtherNameIsIgnored() {
        UUID id = fileAsMarie();
        awaitAssessed(id);

        ClaimResponse decided = as("dupont").contentType(ContentType.JSON)
                .body(Map.of("outcome", "APPROVED", "amount", "4800.00", "adjuster", "someone.else",
                        "rationale", "The repair estimate is fair."))
                .post("/claims/{id}/decision", id).then().statusCode(200).extract().as(ClaimResponse.class);

        assertThat(decided.decision().adjuster()).isEqualTo("dupont");
        AuditEntryResponse decision = trail(id).stream().filter(entry -> entry.action().equals("decision"))
                .findFirst().orElseThrow();
        assertThat(decision.actor()).isEqualTo("dupont");
        assertThat(decision.onBehalfOf()).isEqualTo("dupont");
        assertThat(decision.workload()).isEqualTo("acme-claims");
    }
}
