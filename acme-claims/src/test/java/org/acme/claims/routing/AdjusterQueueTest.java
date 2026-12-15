package org.acme.claims.routing;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.AdjusterClaimResponse;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.ValueTier;
import org.acme.claims.ClaimEntity;
import org.acme.claims.assessment.AssessmentProfile;
import org.acme.claims.assessment.StubCustomerViewer;
import org.acme.claims.assessment.StubDamageAssessor;
import org.acme.claims.assessment.StubEstimateExtractor;
import org.acme.claims.assessment.StubFraudScorer;
import org.acme.claims.assessment.StubPolicyService;
import org.acme.claims.estimate.EstimateLineItem;
import org.acme.claims.estimate.ExtractedEstimate;
import org.acme.claims.fraud.FraudAssessment;
import org.acme.api.claims.FraudLevel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@QuarkusTest
@TestProfile(AssessmentProfile.class)
class AdjusterQueueTest {

    private static final List<String> MARIE_DOCUMENTS =
            List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003");

    @Inject
    StubEstimateExtractor estimates;

    @Inject
    StubFraudScorer frauds;

    @Inject
    StubDamageAssessor damages;

    @Inject
    StubCustomerViewer customers;

    @Inject
    StubPolicyService policies;

    @BeforeEach
    @AfterEach
    void reset() {
        estimates.reset();
        frauds.reset();
        damages.reset();
        customers.reset();
        policies.reset();
        QuarkusTransaction.requiringNew().run(() ->
                ClaimEntity.<ClaimEntity>listAll().forEach(ClaimEntity::delete));
    }

    private static UUID register() {
        Map<String, Object> body = Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20",
                "incidentType", "HAIL",
                "description", "Hail damaged the roof, the hood and the windscreen",
                "documentIds", MARIE_DOCUMENTS);
        return given().contentType(ContentType.JSON).body(body).when().post("/claims").as(ClaimResponse.class).id();
    }

    private static ClaimStatus awaitRouted(UUID id) {
        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(50)).untilAsserted(() ->
                assertThat(statusOf(id)).isIn(ClaimStatus.AWAITING_ADJUSTER, ClaimStatus.APPROVED, ClaimStatus.PAID,
                        ClaimStatus.ASSESSMENT_FAILED));
        return statusOf(id);
    }

    private static ClaimStatus statusOf(UUID id) {
        return given().when().get("/claims/{id}", id).as(ClaimResponse.class).status();
    }

    private static List<String> storedReasons(UUID id) {
        return QuarkusTransaction.requiringNew().call(() ->
                List.copyOf(ClaimEntity.<ClaimEntity>findById(id).routingReasons));
    }

    private static List<AdjusterClaimResponse> queue() {
        return List.of(given().when().get("/adjuster/claims").then().statusCode(200).extract()
                .as(AdjusterClaimResponse[].class));
    }

    @Test
    void marieClaimAwaitsAnAdjusterWithTheStoredReasons() {
        UUID id = register();

        assertThat(awaitRouted(id)).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        assertThat(storedReasons(id)).containsExactly("fraud level MEDIUM", "amount above 2,000.00 EUR");
    }

    @Test
    void aLowFraudSmallClaimWithGrantedCoverageIsApprovedWithoutAnAdjuster() {
        estimates.respondWith(new ExtractedEstimate("Carrosserie Martin", "AB-123-CD",
                List.of(new EstimateLineItem("Repair", new BigDecimal("1200.00"))), new BigDecimal("1200.00"),
                "EUR", true));
        frauds.respondWith(new FraudAssessment(FraudLevel.LOW, List.of(), "No signal."));
        UUID id = register();

        assertThat(awaitRouted(id)).isIn(ClaimStatus.APPROVED, ClaimStatus.PAID);
        assertThat(storedReasons(id)).isEmpty();
        assertThat(queue()).isEmpty();
    }

    @Test
    void theQueueListsTheClaimsAwaitingAnAdjusterWithTheirFigures() {
        UUID id = register();
        awaitRouted(id);

        List<AdjusterClaimResponse> claims = queue();

        assertThat(claims).hasSize(1);
        AdjusterClaimResponse claim = claims.getFirst();
        assertThat(claim.id()).isEqualTo(id);
        assertThat(claim.payableAmount()).isEqualByComparingTo("4800.00");
        assertThat(claim.fraudLevel()).isEqualTo(FraudLevel.MEDIUM);
        assertThat(claim.valueTier()).isEqualTo(ValueTier.HIGH);
        assertThat(claim.routingReasons()).containsExactly("fraud level MEDIUM", "amount above 2,000.00 EUR");
    }

    @Test
    void theQueueSerializesTheValueTierAsItsName() {
        awaitRouted(register());

        String valueTier = given().when().get("/adjuster/claims").then().statusCode(200)
                .extract().jsonPath().getString("[0].valueTier");

        assertThat(valueTier).isEqualTo("HIGH");
    }

    @Test
    void theQueueIsEmptyWhenNoClaimAwaitsAnAdjuster() {
        assertThat(queue()).isEmpty();
    }

    private void deniedCoverageForAHighValueCustomerWithLowFraudAndSmallAmount() {
        policies.denyCoverage();
        frauds.respondWith(new FraudAssessment(FraudLevel.LOW, List.of(), "No signal."));
    }

    @Test
    void aDeniedCoverageForAHighValueCustomerAwaitsAnAdjusterWithTheReason() {
        deniedCoverageForAHighValueCustomerWithLowFraudAndSmallAmount();
        UUID id = register();

        assertThat(awaitRouted(id)).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        assertThat(storedReasons(id)).containsExactly("high value customer and coverage denied");
    }

    @Test
    void theQueueListsAClaimWithDeniedCoverageAndItsReason() {
        deniedCoverageForAHighValueCustomerWithLowFraudAndSmallAmount();
        UUID id = register();
        awaitRouted(id);

        List<AdjusterClaimResponse> claims = queue();

        assertThat(claims).hasSize(1);
        assertThat(claims.getFirst().id()).isEqualTo(id);
        assertThat(claims.getFirst().valueTier()).isEqualTo(ValueTier.HIGH);
        assertThat(claims.getFirst().routingReasons()).containsExactly("high value customer and coverage denied");
    }
}
