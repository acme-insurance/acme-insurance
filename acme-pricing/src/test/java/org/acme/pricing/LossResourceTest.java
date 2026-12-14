package org.acme.pricing;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.acme.api.pricing.LossResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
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

        List<LossResponse> response = read(claimId);

        assertThat(response).hasSize(1);
        assertThat(response.get(0).claimId()).isEqualTo(claimId);
        assertThat(response.get(0).amount()).isEqualByComparingTo(new BigDecimal("4800.00"));
        assertThat(response.get(0).currency()).isEqualTo("EUR");
    }

    @Test
    void returnsAnEmptyListForAClaimWithoutLoss() {
        losses.insertIfAbsent("outbox-rest-2", UUID.randomUUID());

        assertThat(read(UUID.randomUUID())).isEmpty();
    }

    private static List<LossResponse> read(UUID claimId) {
        return given().when().get("/claims/{id}/losses", claimId).then().statusCode(200).extract().body()
                .jsonPath().getList(".", LossResponse.class);
    }
}
