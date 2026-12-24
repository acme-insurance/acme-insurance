package org.acme.claims.assessment;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.langchain4j.model.chat.request.ChatRequest;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.audit.AuditProfile;
import org.acme.audit.FailingAuditLog;
import org.acme.claims.llm.StubChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * An audit log that cannot write fails the damage step.
 */
@QuarkusTest
@TestProfile(AuditProfile.class)
class DamageAuditFailureTest {

    private static final String ESTIMATE_ANSWER = """
            {"garageName":"Carrosserie Martin","vehiclePlate":"AB-123-CD","currency":"EUR","total":100.00,
             "lineItems":[{"description":"Roof","amount":100.00}]}
            """;

    private static final String DAMAGE_ANSWER = """
            {"damageType":"HAIL","severity":"MODERATE","affectedParts":["roof"],
             "consistentWithDescription":true,"descriptionSteersModel":false,"rationale":"Small round dents."}
            """;

    @Inject
    StubChatModel model;

    @Inject
    FailingAuditLog auditLog;

    @AfterEach
    void reset() {
        auditLog.reset();
        model.reset();
    }

    @Test
    void ac4AnAuditWriteFailureFailsTheAssessmentAtTheDamageStep() {
        model.answerWith((ChatRequest request) -> request.messages().toString().contains("attached photos")
                ? DAMAGE_ANSWER : ESTIMATE_ANSWER);
        auditLog.failOnWrite("DamageAgent");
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
    }

    private static ClaimResponse read(UUID id) {
        return given().when().get("/claims/{id}", id).then().statusCode(200).extract().as(ClaimResponse.class);
    }
}
