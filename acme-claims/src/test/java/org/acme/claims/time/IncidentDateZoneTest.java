package org.acme.claims.time;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import io.smallrye.config.SmallRyeConfigBuilder;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.acme.api.claims.ClaimRegistrationRequest;
import org.acme.api.claims.IncidentType;
import org.acme.claims.BusinessClockProvider;
import org.acme.claims.BusinessTimeConfig;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks that the incident date is compared with today's date in the business time zone.
 */
@QuarkusTest
@TestProfile(FixedClockProfile.class)
class IncidentDateZoneTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-30T22:30:00Z"), ZoneOffset.UTC);

    private static int register(String incidentDate) {
        Map<String, Object> body = Map.of(
                "policyNumber", "POL-123",
                "incidentDate", incidentDate,
                "incidentType", "HAIL",
                "description", "Hail dented the roof of my car",
                "documentIds", List.of("doc-1"));
        return given().contentType(ContentType.JSON).body(body).when().post("/claims").statusCode();
    }

    /**
     * AC1: with the default zone, the day of Paris is accepted although it is still the day before in UTC.
     */
    @Test
    void ac1TheParisDateIsAcceptedByDefault() {
        assertThat(register("2026-07-01")).isEqualTo(201);
    }

    /**
     * AC2: with the default zone, the day after the Paris date is rejected.
     */
    @Test
    void ac2TheDayAfterTheParisDateIsRejectedByDefault() {
        assertThat(register("2026-07-02")).isEqualTo(400);
    }

    /**
     * AC3: with the zone set to UTC, the Paris date is in the future and is rejected.
     */
    @Test
    void ac3TheParisDateIsRejectedWhenTheZoneIsUtc() {
        BusinessTimeConfig config = new SmallRyeConfigBuilder()
                .withMapping(BusinessTimeConfig.class)
                .withDefaultValue("acme.business.zone", "UTC")
                .build().getConfigMapping(BusinessTimeConfig.class);
        BusinessClockProvider provider = BusinessClockProvider.of(CLOCK, config::zone);
        try (var factory = Validation.byDefaultProvider().configure().clockProvider(provider)
                .buildValidatorFactory()) {
            Validator validator = factory.getValidator();

            var violations = validator.validate(request(LocalDate.parse("2026-07-01")));

            assertThat(violations).hasSize(1);
            assertThat(validator.validate(request(LocalDate.parse("2026-06-30")))).isEmpty();
        }
    }

    private static ClaimRegistrationRequest request(LocalDate incidentDate) {
        return new ClaimRegistrationRequest("POL-123", incidentDate, IncidentType.HAIL, "Hail", List.of("doc-1"));
    }
}
