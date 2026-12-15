package org.acme.pricing;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;

@QuarkusTest
class LossResourceTest {

    @Inject
    Losses losses;

    @BeforeEach
    void clean() {
        losses.clear();
    }

    @Test
    void returnsTheLossOfAnApprovedClaim() {
        UUID claimId = UUID.randomUUID();
        losses.insertIfAbsent("outbox-rest-1", claimId);
        losses.insertIfAbsent("outbox-rest-other", UUID.randomUUID());

        JsonPath response = read(claimId);

        assertThat(response.getList("$")).hasSize(1);
        assertThat(response.getString("[0].claimId")).isEqualTo(claimId.toString());
        assertThat(new BigDecimal(response.getString("[0].amount"))).isEqualByComparingTo("4800.00");
        assertThat(response.getString("[0].currency")).isEqualTo("EUR");
        assertThat(response.getString("[0].approvedAt")).isEqualTo("2026-12-10T10:15:30Z");
    }

    @Test
    void returnsAnEmptyListForAClaimWithoutLoss() {
        losses.insertIfAbsent("outbox-rest-2", UUID.randomUUID());

        assertThat(read(UUID.randomUUID()).getList("$")).isEmpty();
    }

    private static JsonPath read(UUID claimId) {
        return given().when().get("/claims/{id}/losses", claimId).then().statusCode(200).extract().jsonPath();
    }
}
