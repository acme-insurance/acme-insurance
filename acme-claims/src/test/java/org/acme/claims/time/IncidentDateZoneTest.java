package org.acme.claims.time;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import io.smallrye.config.SmallRyeConfigBuilder;
import jakarta.validation.ClockProvider;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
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
import java.util.Set;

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
     * The same date is rejected when the validator reads the fixed UTC clock as it is, so the test fails
     * without the provider.
     */
    @Test
    void ac1TheParisDateIsAcceptedByDefault() {
        ClockProvider utcProvider = () -> CLOCK;
        BusinessClockProvider parisProvider = BusinessClockProvider.of(CLOCK, () -> configWithZone(null).zone());
        LocalDate parisDate = LocalDate.parse("2026-07-01");

        assertThat(violations(utcProvider, parisDate)).hasSize(1);
        assertThat(violations(parisProvider, parisDate)).isEmpty();
        assertThat(register("2026-07-01")).isEqualTo(201);
    }

    /**
     * AC2: with the default zone, the day after the Paris date is rejected. The Paris date itself is accepted
     * in the same test, so the rejection shows that the cut-off is the Paris day and not the UTC day.
     */
    @Test
    void ac2TheDayAfterTheParisDateIsRejectedByDefault() {
        assertThat(register("2026-07-01")).isEqualTo(201);
        assertThat(register("2026-07-02")).isEqualTo(400);
    }

    /**
     * AC3: with the zone set to UTC, the Paris date is in the future and is rejected.
     */
    @Test
    void ac3TheParisDateIsRejectedWhenTheZoneIsUtc() {
        BusinessClockProvider provider = BusinessClockProvider.of(CLOCK, () -> configWithZone("UTC").zone());

        assertThat(violations(provider, LocalDate.parse("2026-07-01"))).hasSize(1);
        assertThat(violations(provider, LocalDate.parse("2026-06-30"))).isEmpty();
    }

    private static BusinessTimeConfig configWithZone(String zone) {
        SmallRyeConfigBuilder builder = new SmallRyeConfigBuilder().withMapping(BusinessTimeConfig.class);
        if (zone != null) {
            builder.withDefaultValue("acme.business.zone", zone);
        }
        return builder.build().getConfigMapping(BusinessTimeConfig.class);
    }

    private static Set<ConstraintViolation<ClaimRegistrationRequest>> violations(ClockProvider provider,
            LocalDate incidentDate) {
        try (var factory = Validation.byDefaultProvider().configure().clockProvider(provider)
                .buildValidatorFactory()) {
            return factory.getValidator().validate(request(incidentDate));
        }
    }

    private static ClaimRegistrationRequest request(LocalDate incidentDate) {
        return new ClaimRegistrationRequest("POL-123", incidentDate, IncidentType.HAIL, "Hail", List.of("doc-1"));
    }
}
