package org.acme.pricing.risk;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.acme.api.pricing.RiskLevel;
import org.acme.api.pricing.RiskResponse;
import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;

/**
 * {@code GET /policies/{policyNumber}/risk} returns the latest risk of the policy.
 */
@QuarkusTest
class RiskResourceTest {

    @Inject
    Risks risks;

    @Test
    void returnsTheLatestRiskOfThePolicy() {
        String policy = "CAR-RES-" + UUID.randomUUID();
        risks.insert(UUID.randomUUID(), policy, RiskLevel.LOW, "First.", Instant.parse("2026-12-01T10:00:00Z"));
        risks.insert(UUID.randomUUID(), policy, RiskLevel.HIGH, "Second.", Instant.parse("2026-12-02T10:00:00Z"));

        RiskResponse response = given().when().get("/policies/{policyNumber}/risk", policy).then().statusCode(200)
                .extract().as(RiskResponse.class);

        assertThat(response.policyNumber()).isEqualTo(policy);
        assertThat(response.level()).isEqualTo(RiskLevel.HIGH);
        assertThat(response.rationale()).isEqualTo("Second.");
        assertThat(response.assessedAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
    }

    @Test
    void answers404WhenThePolicyHasNoRisk() {
        given().when().get("/policies/{policyNumber}/risk", "CAR-NONE-" + UUID.randomUUID()).then().statusCode(404);
    }
}
