package org.acme.crm.offer;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestProfile(OfferPageSizeTest.SmallPage.class)
class OfferPageSizeTest {

    public static class SmallPage implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("acme.crm.offers.page-size", "3");
        }
    }

    @Test
    void listReturnsTheOldestOffersFirstUpToThePageSize() {
        QuarkusTransaction.requiringNew().run(() -> {
            HailOfferEntity.deleteAll();
            Instant start = Instant.parse("2020-01-01T00:00:00Z");
            for (int i = 9; i >= 0; i--) {
                HailOfferEntity entity = new HailOfferEntity();
                entity.claimId = UUID.randomUUID();
                entity.customerId = "C-page-" + i;
                entity.policyNumber = "P-1";
                entity.text = "text";
                entity.rationale = "rationale";
                entity.status = HailOfferStatus.PROPOSED;
                entity.createdAt = start.plusSeconds(i);
                entity.persist();
            }
        });

        List<Map<String, Object>> offers = given().queryParam("status", "PROPOSED").when().get("/offers")
                .then().statusCode(200).extract().jsonPath().getList("$");

        assertThat(offers).extracting(o -> o.get("customerId"))
                .containsExactly("C-page-0", "C-page-1", "C-page-2");
    }
}
