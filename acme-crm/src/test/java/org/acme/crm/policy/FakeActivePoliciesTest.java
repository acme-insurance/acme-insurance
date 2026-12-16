package org.acme.crm.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import tools.jackson.databind.ObjectMapper;

@QuarkusTest
class FakeActivePoliciesTest {

    @Inject
    ObjectMapper mapper;

    @Inject
    Clock clock;

    private static final PolicyFakeConfig CONFIG = () -> "policy/test-policies.json";

    private static final PolicyFakeConfig SAMPLE = () -> "sample/policies.json";

    private static Clock fixed(String day) {
        return Clock.fixed(LocalDate.parse(day).atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
    }

    @Test
    void policyEndingTheDayBeforeIsExcluded() {
        var policies = new FakeActivePolicies(CONFIG, mapper, fixed("2030-01-11"));
        assertThat(policies.countActive("C-END")).isZero();
    }

    @Test
    void policyEndingThatDayIsIncluded() {
        var policies = new FakeActivePolicies(CONFIG, mapper, fixed("2030-01-10"));
        assertThat(policies.countActive("C-END")).isEqualTo(1);
    }

    @Test
    void ac1_monthsBeforeRenewalOfKnownPolicy() {
        var policies = new FakeActivePolicies(SAMPLE, mapper, fixed("2026-12-15"));
        assertThat(policies.monthsBeforeRenewal("CAR-2024-0042")).hasValue(4);
    }

    @Test
    void ac2_monthsBeforeRenewalOfUnknownPolicyIsEmpty() {
        var policies = new FakeActivePolicies(SAMPLE, mapper, fixed("2026-12-15"));
        assertThat(policies.monthsBeforeRenewal("CAR-0000-0000")).isEmpty();
    }

    @Test
    void yearsAsCustomerCountsFromTheEarliestStartDate() {
        var policies = new FakeActivePolicies(() -> "sample/policies.json", mapper, fixed("2026-12-15"));
        assertThat(policies.yearsAsCustomer("C-1001")).hasValue(10);
    }

    @Test
    void yearsAsCustomerIsEmptyForAnUnknownCustomer() {
        var policies = new FakeActivePolicies(() -> "sample/policies.json", mapper, fixed("2026-12-15"));
        assertThat(policies.yearsAsCustomer("C-UNKNOWN")).isEmpty();
    }

    @Test
    void injectedClockIsTheSystemClock() {
        assertThat(clock.instant()).isBetween(Instant.now().minusSeconds(60), Instant.now().plusSeconds(60));
    }
}
