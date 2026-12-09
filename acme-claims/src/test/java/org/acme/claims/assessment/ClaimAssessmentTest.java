package org.acme.claims.assessment;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@QuarkusTest
@TestProfile(AssessmentProfile.class)
class ClaimAssessmentTest {

    @Inject
    StubEstimateExtractor estimates;

    @Inject
    StubDamageAssessor damages;

    @AfterEach
    void resetStubs() {
        estimates.reset();
        damages.reset();
    }

    private static Map<String, Object> marie(List<String> documentIds) {
        return Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-15",
                "incidentType", "HAIL",
                "description", "Hail damaged the roof, the hood and the windscreen",
                "documentIds", documentIds);
    }

    private static final List<String> MARIE_DOCUMENTS =
            List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003");

    private static Response register(List<String> documentIds) {
        return given().contentType(ContentType.JSON).body(marie(documentIds)).when().post("/claims");
    }

    private static ClaimResponse read(UUID id) {
        return given().when().get("/claims/{id}", id).then().statusCode(200).extract().as(ClaimResponse.class);
    }

    private static ClaimResponse awaitEnd(UUID id) {
        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(50)).untilAsserted(() ->
                assertThat(read(id).status()).isIn(ClaimStatus.PROPOSED, ClaimStatus.ASSESSMENT_FAILED));
        return read(id);
    }

    @Test
    void marieClaimReachesProposedWithEstimateDamageAndCoverage() {
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.PROPOSED);
        assertThat(claim.failure()).isNull();
        assertThat(claim.proposal().estimate().total()).isEqualByComparingTo("5100.00");
        assertThat(claim.proposal().estimate().garageName()).isEqualTo("Carrosserie Martin");
        assertThat(claim.proposal().estimate().lineItems()).hasSize(4);
        assertThat(claim.proposal().damage().damageType()).isEqualTo("HAIL");
        assertThat(claim.proposal().damage().affectedParts()).containsExactly("roof", "hood", "windscreen");
        assertThat(claim.proposal().coverage().covered()).isTrue();
        assertThat(claim.proposal().coverage().payableAmount()).isEqualByComparingTo(new BigDecimal("4800.00"));
    }

    @Test
    void theClaimShowsTheRationaleOfEachStep() {
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();
        awaitEnd(id);

        ClaimResponse claim = read(id);

        assertThat(claim.proposal().estimate().rationale()).isNotBlank();
        assertThat(claim.proposal().damage().rationale()).isEqualTo(StubDamageAssessor.HAIL.rationale());
        assertThat(claim.proposal().coverage().rationale()).contains("4800.00");
    }

    @Test
    void anAgentThatThrowsFailsTheAssessmentAndStoresNoProposal() {
        estimates.failWith(new IllegalStateException("model timed out"));
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failure().step()).isEqualTo("estimate");
        assertThat(claim.failure().reason()).isEqualTo("The estimate could not be extracted");
        assertThat(claim.proposal()).isNull();
    }

    @Test
    void aDamageAgentThatThrowsNamesTheDamageStep() {
        damages.failWith(new IllegalStateException("unreadable photo"));
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failure().step()).isEqualTo("damage");
        assertThat(claim.failure().reason()).isEqualTo("The photos could not be assessed");
        assertThat(claim.proposal()).isNull();
    }

    @Test
    void anUnexpectedExceptionStillEndsInAssessmentFailedWithoutLeakingItsMessage() {
        UUID id = register(List.of("DOC-EST-1001", StubDocumentService.BROKEN)).as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failure().step()).isEqualTo("documents");
        assertThat(claim.failure().reason()).doesNotContain("Marie");
        assertThat(claim.proposal()).isNull();
    }

    @Test
    void anUnknownDocumentIdFailsTheAssessmentWithThatId() {
        UUID id = register(List.of("DOC-EST-1001", "DOC-MISSING-9")).as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failure().reason()).contains("DOC-MISSING-9");
        assertThat(claim.proposal()).isNull();
    }

    @Test
    void registrationReturns201WithoutWaitingForTheAssessment() {
        CountDownLatch gate = new CountDownLatch(1);
        estimates.waitFor(gate);
        try {
            Response response = register(MARIE_DOCUMENTS);

            assertThat(response.statusCode()).isEqualTo(201);
            UUID id = response.as(ClaimResponse.class).id();
            assertThat(read(id).status()).isIn(ClaimStatus.REGISTERED, ClaimStatus.ASSESSING);

            gate.countDown();
            assertThat(awaitEnd(id).status()).isEqualTo(ClaimStatus.PROPOSED);
        } finally {
            gate.countDown();
        }
    }
}
