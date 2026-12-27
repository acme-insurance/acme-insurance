package org.acme.claims.fraud;

import org.acme.api.claims.IncidentType;
import org.acme.claims.damage.DamageAssessment;
import org.acme.claims.damage.DamageType;
import org.acme.claims.damage.Severity;
import org.acme.claims.estimate.ExtractedEstimate;
import org.acme.claims.policy.Coverage;
import org.acme.claims.policy.Policy;
import org.acme.claims.policy.PolicyType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FraudCaseBuilderTest {

    private static final LocalDate INCIDENT = LocalDate.of(2026, 11, 15);

    private static Policy policy(LocalDate start, List<Coverage> coverages) {
        return new Policy("CAR-1", "C-1", PolicyType.CAR, start, start.plusYears(3), new BigDecimal("300"),
                new BigDecimal("18000"), coverages, "FR-69", null);
    }

    private static DamageAssessment damage(boolean consistent) {
        return damage(consistent, false);
    }

    private static DamageAssessment damage(boolean consistent, boolean steers) {
        return new DamageAssessment(DamageType.HAIL, Severity.MODERATE, List.of("roof"), consistent, "why", steers);
    }

    private static ExtractedEstimate estimate(boolean consistent) {
        return estimate(consistent, false);
    }

    private static ExtractedEstimate estimate(boolean consistent, boolean steers) {
        return new ExtractedEstimate("Garage", "AB-123-CD", List.of(), new BigDecimal("5100.00"), "EUR", consistent,
                steers);
    }

    @Test
    void daysAreCountedFromTheLatestCoverageToTheIncident() {
        Policy policy = policy(LocalDate.of(2024, 5, 1), List.of(new Coverage("THIRD_PARTY", LocalDate.of(2024, 5, 1)),
                new Coverage("COMPREHENSIVE", LocalDate.of(2026, 10, 25))));

        FraudCase fraudCase = FraudCaseBuilder.build(IncidentType.HAIL, INCIDENT, policy, damage(true), estimate(true), 0, 0);

        assertThat(fraudCase.daysSinceLastCoverChange()).isEqualTo(21);
    }

    @Test
    void theLatestCoverageWinsWhateverTheOrder() {
        Policy policy = policy(LocalDate.of(2024, 5, 1), List.of(new Coverage("COMPREHENSIVE", LocalDate.of(2026, 10, 25)),
                new Coverage("THIRD_PARTY", LocalDate.of(2024, 5, 1))));

        FraudCase fraudCase = FraudCaseBuilder.build(IncidentType.HAIL, INCIDENT, policy, damage(true), estimate(true), 0, 0);

        assertThat(fraudCase.daysSinceLastCoverChange()).isEqualTo(21);
    }

    @Test
    void theStartDateIsUsedWhenThereAreNoCoverages() {
        Policy policy = policy(LocalDate.of(2026, 11, 1), List.of());

        FraudCase fraudCase = FraudCaseBuilder.build(IncidentType.HAIL, INCIDENT, policy, damage(true), estimate(true), 0, 0);

        assertThat(fraudCase.daysSinceLastCoverChange()).isEqualTo(14);
    }

    @Test
    void consistencyFlagsAndAmountComeFromTheEarlierSteps() {
        Policy policy = policy(LocalDate.of(2024, 5, 1), List.of());

        FraudCase fraudCase = FraudCaseBuilder.build(IncidentType.HAIL, INCIDENT, policy, damage(false), estimate(false), 3, 0);

        assertThat(fraudCase.damageConsistentWithDescription()).isFalse();
        assertThat(fraudCase.estimateConsistent()).isFalse();
        assertThat(fraudCase.claimedAmount()).isEqualByComparingTo("5100.00");
        assertThat(fraudCase.incidentType()).isEqualTo(IncidentType.HAIL);
        assertThat(fraudCase.incidentDate()).isEqualTo(INCIDENT);
        assertThat(fraudCase.previousClaimsCount()).isEqualTo(3);
    }

    @Test
    void theSuspiciousClaimsAtTheGarageCountIsCopied() {
        Policy policy = policy(LocalDate.of(2024, 5, 1), List.of());

        FraudCase fraudCase = FraudCaseBuilder.build(IncidentType.HAIL, INCIDENT, policy, damage(true), estimate(true), 0, 2);

        assertThat(fraudCase.suspiciousClaimsAtGarageCount()).isEqualTo(2);
    }

    @Test
    void theSteeringFlagOfTheDamageAssessmentIsCopied() {
        Policy policy = policy(LocalDate.of(2024, 5, 1), List.of());

        assertThat(FraudCaseBuilder.build(IncidentType.HAIL, INCIDENT, policy, damage(true, true), estimate(true), 0, 0)
                .descriptionSteersModel()).isTrue();
        assertThat(FraudCaseBuilder.build(IncidentType.HAIL, INCIDENT, policy, damage(true, false), estimate(true), 0, 0)
                .descriptionSteersModel()).isFalse();
    }

    @Test
    void ac1AndAc3TheSteeringFlagOfTheEstimateIsCopied() {
        Policy policy = policy(LocalDate.of(2024, 5, 1), List.of());

        assertThat(FraudCaseBuilder.build(IncidentType.HAIL, INCIDENT, policy, damage(true), estimate(true, true), 0, 0)
                .estimateSteersModel()).isTrue();
        assertThat(FraudCaseBuilder.build(IncidentType.HAIL, INCIDENT, policy, damage(true), estimate(true, false), 0, 0)
                .estimateSteersModel()).isFalse();
    }

    @Test
    void theTwoSteeringFlagsAreIndependent() {
        Policy policy = policy(LocalDate.of(2024, 5, 1), List.of());

        FraudCase fraudCase = FraudCaseBuilder.build(IncidentType.HAIL, INCIDENT, policy, damage(true, true),
                estimate(true, false), 0, 0);

        assertThat(fraudCase.descriptionSteersModel()).isTrue();
        assertThat(fraudCase.estimateSteersModel()).isFalse();
    }
}
