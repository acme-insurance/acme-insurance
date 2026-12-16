package org.acme.crm.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

/**
 * Checks that the {@link FakeActivePolicies} bean takes its date from the injected {@link Clock} bean.
 */
@QuarkusTest
@TestProfile(FakeActivePoliciesBeanTest.ClockProfile.class)
class FakeActivePoliciesBeanTest {

    /**
     * Last day of the policy of customer C-END in {@code policy/test-policies.json}.
     */
    private static final LocalDate END_DATE = LocalDate.parse("2030-01-10");

    @Inject
    FakeActivePolicies policies;

    @Test
    void policyEndingTodayIsCounted() {
        SettableClockProducer.today = END_DATE;
        assertThat(policies.countActive("C-END")).isEqualTo(1);
    }

    @Test
    void policyEndedYesterdayIsNotCounted() {
        SettableClockProducer.today = END_DATE.plusDays(1);
        assertThat(policies.countActive("C-END")).isZero();
    }

    /**
     * Test profile that replaces the clock bean and points the fake to the test policies.
     */
    public static class ClockProfile implements QuarkusTestProfile {

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(SettableClockProducer.class);
        }

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("acme.crm.policy.fake.policies-resource", "policy/test-policies.json");
        }

        @Override
        public List<TestResourceEntry> testResources() {
            return List.of();
        }
    }

    /**
     * Produces a clock whose day the test sets.
     */
    @Alternative
    @ApplicationScoped
    public static class SettableClockProducer {

        static volatile LocalDate today = END_DATE;

        /**
         * Produces a clock that reads the day set by the test.
         *
         * @return the clock
         */
        @Produces
        @ApplicationScoped
        public Clock clock() {
            return new Clock() {
                @Override
                public ZoneId getZone() {
                    return ZoneOffset.UTC;
                }

                @Override
                public Clock withZone(ZoneId zone) {
                    return this;
                }

                @Override
                public Instant instant() {
                    return today.atStartOfDay().toInstant(ZoneOffset.UTC);
                }
            };
        }
    }
}
