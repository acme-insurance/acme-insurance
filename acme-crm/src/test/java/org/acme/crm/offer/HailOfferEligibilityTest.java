package org.acme.crm.offer;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import org.acme.api.claims.IncidentType;
import org.acme.crm.policy.PolicyFacts;
import org.acme.crm.policy.PolicyOption;
import org.acme.crm.policy.ProductType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HailOfferEligibilityTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);

    private final HailOfferEligibility rule = new HailOfferEligibility(
            Clock.fixed(Instant.parse("2026-12-16T10:00:00Z"), ZoneOffset.UTC));

    private static PolicyFacts policy(ProductType type, List<PolicyOption> options, LocalDate start, LocalDate end) {
        return new PolicyFacts(type, options, start, end);
    }

    private static PolicyFacts activeCar(List<PolicyOption> options) {
        return policy(ProductType.CAR, options, TODAY.minusYears(1), TODAY.plusYears(1));
    }

    @Test
    void ac1_hailClaimOnActiveCarPolicyWithoutOption() {
        assertThat(rule.isEligible(activeCar(List.of()), IncidentType.HAIL)).isTrue();
    }

    @Test
    void ac1_policyEndingTodayIsActive() {
        PolicyFacts facts = policy(ProductType.CAR, List.of(), TODAY.minusYears(1), TODAY);
        assertThat(rule.isEligible(facts, IncidentType.HAIL)).isTrue();
    }

    @Test
    void ac2_carPolicyWithHailProtection() {
        assertThat(rule.isEligible(activeCar(List.of(PolicyOption.HAIL_PROTECTION)), IncidentType.HAIL)).isFalse();
    }

    @Test
    void ac3_policyThatIsNotACarPolicy() {
        PolicyFacts facts = policy(ProductType.HOME, List.of(), TODAY.minusYears(1), TODAY.plusYears(1));
        assertThat(rule.isEligible(facts, IncidentType.HAIL)).isFalse();
    }

    @Test
    void ac4_expiredPolicy() {
        PolicyFacts facts = policy(ProductType.CAR, List.of(), TODAY.minusYears(2), TODAY.minusDays(1));
        assertThat(rule.isEligible(facts, IncidentType.HAIL)).isFalse();
    }

    @Test
    void ac4_policyNotStartedYet() {
        PolicyFacts facts = policy(ProductType.CAR, List.of(), TODAY.plusDays(1), TODAY.plusYears(1));
        assertThat(rule.isEligible(facts, IncidentType.HAIL)).isFalse();
    }

    @Test
    void ac5_claimThatIsNotHail() {
        // HAIL is the only IncidentType for now, so a missing type stands for "not HAIL".
        assertThat(rule.isEligible(activeCar(List.of()), null)).isFalse();
    }
}
