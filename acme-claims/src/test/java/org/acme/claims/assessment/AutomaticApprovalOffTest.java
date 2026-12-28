package org.acme.claims.assessment;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.AdjusterClaimResponse;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.FraudLevel;
import org.acme.claims.ClaimCleanup;
import org.acme.claims.estimate.EstimateLineItem;
import org.acme.claims.estimate.ExtractedEstimate;
import org.acme.claims.fraud.FraudAssessment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * With automatic approval off, a claim that would otherwise be approved waits for an adjuster.
 */
@QuarkusTest
@TestProfile(AutomaticApprovalOffProfile.class)
class AutomaticApprovalOffTest {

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
        ClaimCleanup.deleteAll();
    }

    @Test
    void ac1ACoveredLowFraudClaimAwaitsAnAdjusterWithTheReason() {
        estimates.respondWith(new ExtractedEstimate("Carrosserie Martin", "AB-123-CD",
                List.of(new EstimateLineItem("Repair", new BigDecimal("1000.00"))), new BigDecimal("1000.00"),
                "EUR", true));
        frauds.respondWith(new FraudAssessment(FraudLevel.LOW, List.of(), "No signal."));
        Map<String, Object> body = Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20",
                "incidentType", "HAIL",
                "description", "Hail damaged the roof, the hood and the windscreen",
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
        UUID id = given().contentType(ContentType.JSON).body(body).when().post("/claims").as(ClaimResponse.class).id();

        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(50)).untilAsserted(() ->
                assertThat(given().when().get("/claims/{id}", id).then().statusCode(200).extract()
                        .as(ClaimResponse.class).status()).isIn(ClaimStatus.AWAITING_ADJUSTER, ClaimStatus.APPROVED,
                        ClaimStatus.PAID, ClaimStatus.ASSESSMENT_FAILED));

        ClaimResponse claim = given().when().get("/claims/{id}", id).as(ClaimResponse.class);
        assertThat(claim.status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        assertThat(claim.decision()).isNull();
        assertThat(queue()).filteredOn(item -> item.id().equals(id)).singleElement()
                .satisfies(item -> assertThat(item.routingReasons()).contains("automatic approval is off"));
    }

    private static List<AdjusterClaimResponse> queue() {
        List<AdjusterClaimResponse> all = new ArrayList<>();
        for (int page = 0;; page++) {
            List<AdjusterClaimResponse> items = List.of(given().queryParam("page", page).when()
                    .get("/adjuster/claims").then().statusCode(200).extract().as(AdjusterClaimResponse[].class));
            if (items.isEmpty()) {
                return all;
            }
            all.addAll(items);
        }
    }
}
