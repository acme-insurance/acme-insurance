package org.acme.claims.assessment;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import io.quarkus.narayana.jta.QuarkusTransaction;
import org.acme.api.claims.IncidentType;
import org.acme.api.claims.RetentionRisk;
import org.acme.api.claims.ValueTier;
import org.acme.claims.ClaimEntity;
import org.acme.claims.estimate.ExtractedEstimate;
import org.acme.claims.fraud.FraudCase;
import org.acme.api.claims.FraudLevel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.acme.claims.ClaimAssessor;
import org.acme.claims.fraud.FraudAssessment;
import java.util.Arrays;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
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

    @Inject
    StubFraudScorer frauds;

    @Inject
    StubCustomerViewer customers;

    @AfterEach
    void resetStubs() {
        estimates.reset();
        damages.reset();
        frauds.reset();
        customers.reset();
    }

    private static Map<String, Object> marie(List<String> documentIds) {
        return Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20",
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
                assertThat(read(id).status()).isNotIn(ClaimStatus.REGISTERED, ClaimStatus.ASSESSING));
        return read(id);
    }

    @Test
    void marieClaimReachesProposedWithEstimateDamageAndCoverage() {
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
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
    void ac1MarieClaimAwaitingAnAdjusterReservesThePayableAmount() {
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        assertThat(claim.reserveAmount()).isEqualByComparingTo("4800.00");
    }

    @Test
    void theProposalCarriesTheFlagOfADescriptionThatSteersTheModel() {
        damages.answerWith(StubDamageAssessor.STEERED);
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.proposal().damage().descriptionSteersModel()).isTrue();
    }

    private void aSmallEstimateWithLowFraud(org.acme.claims.damage.DamageAssessment damage) {
        estimates.respondWith(new ExtractedEstimate("Carrosserie Martin", "AB-123-CD", List.of(),
                new BigDecimal("1000.00"), "EUR", true));
        damages.answerWith(damage);
        frauds.respondWith(new FraudAssessment(FraudLevel.LOW, List.of(), "Nothing suspicious."));
    }

    @Test
    void aSteeredClaimWithLowFraudAndASmallAmountWaitsForTheAdjuster() {
        aSmallEstimateWithLowFraud(StubDamageAssessor.STEERED);
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.proposal().coverage().payableAmount()).isLessThan(new BigDecimal("2000.00"));
        assertThat(claim.status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        assertThat(claim.failure()).isNull();
        assertThat(frauds.cases()).singleElement().satisfies(c -> assertThat(c.descriptionSteersModel()).isTrue());
    }

    @Test
    void anUnsteeredClaimWithLowFraudAndASmallAmountIsNotSentToTheAdjuster() {
        aSmallEstimateWithLowFraud(StubDamageAssessor.HAIL);
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.proposal().coverage().payableAmount()).isLessThan(new BigDecimal("2000.00"));
        assertThat(claim.status()).isNotEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        assertThat(claim.failure()).isNull();
    }

    private void aSmallEstimateWithLowFraud(boolean textSteersModel) {
        estimates.respondWith(new ExtractedEstimate("Carrosserie Martin", "AB-123-CD", List.of(),
                new BigDecimal("1000.00"), "EUR", true, textSteersModel));
        damages.answerWith(StubDamageAssessor.HAIL);
        frauds.respondWith(new FraudAssessment(FraudLevel.LOW, List.of(), "Nothing suspicious."));
    }

    @Test
    void ac1ASteeringEstimateWithLowFraudAndASmallAmountWaitsForTheAdjuster() {
        aSmallEstimateWithLowFraud(true);
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.proposal().coverage().covered()).isTrue();
        assertThat(claim.status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
    }

    @Test
    void ac2AnEstimateThatDoesNotSteerWithLowFraudAndASmallAmountIsApproved() {
        aSmallEstimateWithLowFraud(false);
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isIn(ClaimStatus.APPROVED, ClaimStatus.PAID);
    }

    @Test
    void ac3TheEstimateStepOfASteeredProposalCarriesTheFlag() {
        aSmallEstimateWithLowFraud(true);
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();

        awaitEnd(id);

        assertThat(read(id).proposal().estimate().textSteersModel()).isTrue();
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
    void aClaimWithOnlyImagesFailsAtTheEstimateStep() {
        UUID id = register(List.of("DOC-IMG-1001", "DOC-IMG-1002")).as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failure().step()).isEqualTo("estimate");
        assertThat(claim.proposal()).isNull();
    }

    @Test
    void aClaimWithoutAnyImageFailsAtTheDamageStep() {
        UUID id = register(List.of("DOC-EST-1001")).as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failure().step()).isEqualTo("damage");
        assertThat(claim.proposal()).isNull();
    }

    @Test
    void aPolicyTheServiceDoesNotKnowFailsAtTheCoverageStep() {
        Map<String, Object> body = new java.util.HashMap<>(marie(MARIE_DOCUMENTS));
        body.put("policyNumber", "CAR-0000-0000");
        UUID id = given().contentType(ContentType.JSON).body(body).when().post("/claims")
                .as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failure().step()).isEqualTo("coverage");
        assertThat(claim.failure().reason()).contains("CAR-0000-0000");
        assertThat(claim.proposal()).isNull();
    }

    @Test
    void startingAnAssessmentSetsAssessingSince() {
        CountDownLatch gate = new CountDownLatch(1);
        estimates.waitFor(gate);
        try {
            Instant before = Instant.now();
            UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();

            await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                    assertThat(assessingSince(id)).isAfterOrEqualTo(before));
        } finally {
            gate.countDown();
        }
    }

    private static Instant assessingSince(UUID id) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = ClaimEntity.findById(id);
            return claim.assessingSince;
        });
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
            assertThat(awaitEnd(id).status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        } finally {
            gate.countDown();
        }
    }

    @Test
    void marieClaimStoresTheFraudAssessmentAndTheCustomerView() {
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        assertThat(claim.proposal().fraud().level()).isEqualTo(FraudLevel.MEDIUM);
        assertThat(claim.proposal().fraud().signals()).isEqualTo(StubFraudScorer.MEDIUM.signals());
        assertThat(claim.proposal().fraud().rationale()).isEqualTo(StubFraudScorer.MEDIUM.rationale());
        assertThat(claim.proposal().customer().valueTier()).isEqualTo(ValueTier.HIGH);
        assertThat(claim.proposal().customer().retentionRisk()).isEqualTo(RetentionRisk.MEDIUM);
        assertThat(claim.proposal().customer().productsHeld()).containsExactly("CAR", "HOME", "LIFE");
        assertThat(claim.proposal().customer().summary()).isNotBlank();
    }

    @Test
    void theFraudAgentReceivesTheDerivedFactsOfMarieClaim() {
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();
        awaitEnd(id);

        assertThat(frauds.cases()).hasSize(1);
        FraudCase fraudCase = frauds.cases().getFirst();
        assertThat(fraudCase.daysSinceLastCoverChange()).isEqualTo(21);
        assertThat(fraudCase.damageConsistentWithDescription()).isTrue();
        assertThat(fraudCase.estimateConsistent()).isTrue();
        assertThat(fraudCase.claimedAmount()).isEqualByComparingTo("5100.00");
    }

    @Test
    void thePreviousClaimsCountCountsTheEarlierClaimsWithoutTheAssessedOne() {
        UUID first = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();
        awaitEnd(first);
        UUID second = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();
        awaitEnd(second);

        assertThat(frauds.cases()).hasSize(2);
        assertThat(frauds.cases().get(1).previousClaimsCount())
                .isEqualTo(frauds.cases().get(0).previousClaimsCount() + 1);
    }

    @Test
    void theFraudAgentReceivesTheCountOfSuspiciousEarlierClaimsAtTheGarage() {
        estimates.respondWith(new ExtractedEstimate("Garage Assessed", "AB-123-CD", List.of(),
                new BigDecimal("5100.00"), "EUR", true));
        Instant before = Instant.now().minusSeconds(60);
        QuarkusTransaction.requiringNew().run(() -> {
            persistScored("garage assessed ", FraudLevel.MEDIUM, before);
            persistScored(" GARAGE ASSESSED", FraudLevel.HIGH, before.plusSeconds(1));
            persistScored("Garage Assessed", FraudLevel.LOW, before.plusSeconds(2));
            persistScored("Garage Elsewhere", FraudLevel.HIGH, before.plusSeconds(3));
        });
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();
        awaitEnd(id);

        assertThat(frauds.cases()).hasSize(1);
        assertThat(frauds.cases().getFirst().suspiciousClaimsAtGarageCount()).isEqualTo(2);
    }

    private static void persistScored(String garage, FraudLevel level, Instant registeredAt) {
        ClaimEntity claim = new ClaimEntity();
        claim.policyNumber = "SCORED-POLICY";
        claim.registeredAt = registeredAt;
        claim.incidentDate = LocalDate.of(2026, 11, 20);
        claim.incidentType = IncidentType.HAIL;
        claim.description = "Hail damage";
        claim.status = ClaimStatus.AWAITING_ADJUSTER;
        claim.garageName = garage;
        claim.fraudLevel = level;
        claim.persist();
    }

    @ParameterizedTest
    @EnumSource(FraudLevel.class)
    void theFraudLevelOfTheAssessmentIsStoredOnTheClaim(FraudLevel level) {
        frauds.respondWith(new FraudAssessment(level, List.of("signal"), "Rationale."));
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();
        awaitEnd(id);

        FraudLevel stored = QuarkusTransaction.requiringNew().call(() -> ((ClaimEntity) ClaimEntity.findById(id)).fraudLevel);

        assertThat(stored).isEqualTo(level);
    }

    @Test
    void theAssessorDoesNotParseTheFraudLevelBackFromAString() {
        assertThat(Arrays.stream(ClaimAssessor.class.getDeclaredMethods()).map(java.lang.reflect.Method::getName))
                .doesNotContain("fraudLevelOf");
    }

    @Test
    void theGarageAndFraudLevelOfAProposedClaimAreStoredForLaterClaims() {
        estimates.respondWith(new ExtractedEstimate("Garage Stored", "AB-123-CD", List.of(),
                new BigDecimal("5100.00"), "EUR", true));
        UUID first = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();
        awaitEnd(first);
        UUID second = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();
        awaitEnd(second);

        assertThat(frauds.cases()).hasSize(2);
        assertThat(frauds.cases().get(0).suspiciousClaimsAtGarageCount()).isZero();
        assertThat(frauds.cases().get(1).suspiciousClaimsAtGarageCount()).isEqualTo(1);
    }

    @Test
    void aFraudAgentThatThrowsNamesTheFraudStep() {
        frauds.failWith(new IllegalStateException("model timed out"));
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failure().step()).isEqualTo("fraud");
        assertThat(claim.failure().reason()).isEqualTo("The fraud score could not be computed");
        assertThat(claim.proposal()).isNull();
    }

    @Test
    void aCustomerViewerThatThrowsNamesTheCustomerStep() {
        customers.failWith(new IllegalStateException("model timed out"));
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failure().step()).isEqualTo("customer");
        assertThat(claim.failure().reason()).isEqualTo("The customer view could not be built");
        assertThat(claim.proposal()).isNull();
    }

    @Test
    void anUnknownCustomerNamesTheCustomerStep() {
        customers.unknownCustomer();
        UUID id = register(MARIE_DOCUMENTS).as(ClaimResponse.class).id();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failure().step()).isEqualTo("customer");
        assertThat(claim.proposal()).isNull();
    }
}
