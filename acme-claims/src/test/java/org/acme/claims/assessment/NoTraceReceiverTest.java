package org.acme.claims.assessment;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;

/**
 * Without a trace receiver (the tests export spans to a port where nobody listens) the assessment ends as it does with one (ADR 0016).
 */
@QuarkusTest
@TestProfile(AssessmentProfile.class)
class NoTraceReceiverTest {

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
    void ac4AClaimIsAssessedAndApprovedWhenNoReceiverListens() {
        estimates.respondWith(new ExtractedEstimate("Carrosserie Martin", "AB-123-CD",
                List.of(new EstimateLineItem("Repair", new BigDecimal("1200.00"))), new BigDecimal("1200.00"),
                "EUR", true));
        frauds.respondWith(new FraudAssessment(FraudLevel.LOW, List.of(), "No signal."));
        UUID id = given().contentType(ContentType.JSON).body(Map.of("policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20", "incidentType", "HAIL",
                "description", "Hail damaged the roof, the hood and the windscreen",
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003")))
                .when().post("/claims").as(ClaimResponse.class).id();

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            ClaimResponse claim = given().when().get("/claims/{id}", id).then().statusCode(200).extract()
                    .as(ClaimResponse.class);
            assertThat(claim.status()).isIn(ClaimStatus.APPROVED, ClaimStatus.PAID);
        });
    }
}
