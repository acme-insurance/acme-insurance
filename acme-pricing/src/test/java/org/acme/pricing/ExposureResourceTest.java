package org.acme.pricing;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import org.acme.api.claims.IncidentType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;

@QuarkusTest
class ExposureResourceTest {

    @Inject
    Losses losses;

    @BeforeEach
    void clean() {
        losses.clear();
    }

    @Test
    void sumsTheHailLossesOfTheRegion() {
        Instant recent = Instant.now().minus(Duration.ofDays(10));
        losses.insertLoss("exp-1", "FR-69", IncidentType.HAIL, "4800.00", recent);
        losses.insertLoss("exp-2", "FR-69", IncidentType.HAIL, "1200.00", recent);
        losses.insertLoss("exp-3", "FR-69", IncidentType.HAIL, "900.00", recent);

        JsonPath response = read("FR-69");

        assertThat(response.getLong("losses")).isEqualTo(3);
        assertThat(new BigDecimal(response.getString("total"))).isEqualByComparingTo("6900.00");
    }

    @Test
    void ignoresOtherRegionsAndLossesOlderThanThePeriod() {
        Instant recent = Instant.now().minus(Duration.ofDays(10));
        losses.insertLoss("exp-4", "FR-69", IncidentType.HAIL, "100.00", recent);
        losses.insertLoss("exp-5", "FR-75", IncidentType.HAIL, "5000.00", recent);
        losses.insertLoss("exp-6", "FR-69", IncidentType.HAIL, "7000.00", Instant.now().minus(Duration.ofDays(91)));

        JsonPath response = read("FR-69");

        assertThat(response.getLong("losses")).isEqualTo(1);
        assertThat(new BigDecimal(response.getString("total"))).isEqualByComparingTo("100.00");
    }

    @Test
    void countsOnlyTheEurLosses() {
        Instant recent = Instant.now().minus(Duration.ofDays(10));
        losses.insertLoss("exp-7", "FR-69", IncidentType.HAIL, "300.00", "EUR", recent);
        losses.insertLoss("exp-8", "FR-69", IncidentType.HAIL, "5000.00", "USD", recent);

        JsonPath response = read("FR-69");

        assertThat(response.getLong("losses")).isEqualTo(1);
        assertThat(new BigDecimal(response.getString("total"))).isEqualByComparingTo("300.00");
    }

    @Test
    void rejectsARequestWithoutIncidentType() {
        losses.insertLoss("exp-9", "FR-69", IncidentType.HAIL, "300.00", Instant.now().minus(Duration.ofDays(10)));

        given().when().get("/exposures/{region}", "FR-69").then().statusCode(400);
    }

    @Test
    void returnsZeroForARegionWithoutLoss() {
        JsonPath response = read("FR-13");

        assertThat(response.getLong("losses")).isZero();
        assertThat(new BigDecimal(response.getString("total"))).isEqualByComparingTo("0.00");
    }

    @Test
    void rejectsARegionThatIsNotAnIso3166Code() {
        given().queryParam("incidentType", "HAIL").when().get("/exposures/{region}", "lyon")
                .then().statusCode(400);
    }

    private static JsonPath read(String region) {
        return given().queryParam("incidentType", "HAIL").when().get("/exposures/{region}", region)
                .then().statusCode(200).extract().jsonPath();
    }
}
