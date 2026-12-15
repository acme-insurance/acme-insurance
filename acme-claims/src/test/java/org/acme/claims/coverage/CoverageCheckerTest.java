package org.acme.claims.coverage;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.api.claims.IncidentType;
import org.acme.claims.policy.Coverage;
import org.acme.claims.policy.Policy;
import org.acme.claims.policy.PolicyType;
import org.acme.claims.policy.PolicyService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

@QuarkusTest
class CoverageCheckerTest {

    @Inject
    CoverageChecker checker;

    @Inject
    PolicyService policyService;

    private Policy car() {
        return policyService.findPolicy("CAR-2024-0042").orElseThrow();
    }

    @Test
    void hailAfterComprehensiveStartedIsCoveredMinusDeductible() {
        CoverageResult result = checker.check(car(), LocalDate.of(2026, 11, 20), IncidentType.HAIL,
                new BigDecimal("5100.00"));

        assertThat(result.covered()).isTrue();
        assertThat(result.payableAmount()).isEqualByComparingTo("4800.00");
        assertThat(result.deductible()).isEqualByComparingTo("300");
        assertThat(result.rationale()).isNotBlank();
    }

    @Test
    void incidentBeforeComprehensiveStartedIsNotCovered() {
        CoverageResult result = checker.check(car(), LocalDate.of(2026, 10, 30).minusDays(1), IncidentType.HAIL,
                new BigDecimal("5100.00"));

        assertThat(result.covered()).isFalse();
        assertThat(result.payableAmount()).isEqualByComparingTo("0");
        assertThat(result.rationale()).containsIgnoringCase("COMPREHENSIVE");
    }

    @Test
    void incidentOnTheDayComprehensiveStartedIsCovered() {
        CoverageResult result = checker.check(car(), LocalDate.of(2026, 10, 30), IncidentType.HAIL,
                new BigDecimal("1000"));

        assertThat(result.covered()).isTrue();
        assertThat(result.payableAmount()).isEqualByComparingTo("700");
    }

    @Test
    void incidentOutsideThePolicyPeriodIsNotCovered() {
        Policy car = car();

        for (LocalDate date : new LocalDate[] {car.startDate().minusDays(1), car.endDate().plusDays(1)}) {
            CoverageResult result = checker.check(car, date, IncidentType.HAIL, new BigDecimal("5100.00"));

            assertThat(result.covered()).isFalse();
            assertThat(result.payableAmount()).isEqualByComparingTo("0");
            assertThat(result.rationale()).containsIgnoringCase("not active");
        }
    }

    @Test
    void claimAboveDeductiblePlusLimitPaysTheLimit() {
        CoverageResult result = checker.check(car(), LocalDate.of(2026, 11, 20), IncidentType.HAIL,
                new BigDecimal("50000"));

        assertThat(result.covered()).isTrue();
        assertThat(result.payableAmount()).isEqualByComparingTo("18000");
    }

    @Test
    void claimBelowTheDeductiblePaysNothing() {
        CoverageResult result = checker.check(car(), LocalDate.of(2026, 11, 20), IncidentType.HAIL,
                new BigDecimal("200"));

        assertThat(result.payableAmount()).isEqualByComparingTo("0");
    }

    private Policy comprehensiveFromTheFirstDay() {
        Policy car = car();
        return new Policy(car.number(), car.customerId(), PolicyType.CAR, car.startDate(), car.endDate(),
                car.deductible(), car.limit(), List.of(new Coverage("COMPREHENSIVE", car.startDate())), car.region(), null);
    }

    @Test
    void incidentOnThePolicyStartDateIsCovered() {
        Policy policy = comprehensiveFromTheFirstDay();

        CoverageResult result = checker.check(policy, policy.startDate(), IncidentType.HAIL, new BigDecimal("1000"));

        assertThat(result.covered()).isTrue();
        assertThat(result.payableAmount()).isEqualByComparingTo("700");
    }

    @Test
    void incidentOnThePolicyEndDateIsCovered() {
        Policy policy = comprehensiveFromTheFirstDay();

        CoverageResult result = checker.check(policy, policy.endDate(), IncidentType.HAIL, new BigDecimal("1000"));

        assertThat(result.covered()).isTrue();
        assertThat(result.payableAmount()).isEqualByComparingTo("700");
    }

    @Test
    void claimExactlyDeductiblePlusLimitPaysTheLimit() {
        Policy car = car();
        BigDecimal claimed = car.deductible().add(car.limit());

        CoverageResult result = checker.check(car, LocalDate.of(2026, 11, 20), IncidentType.HAIL, claimed);

        assertThat(result.covered()).isTrue();
        assertThat(result.payableAmount()).isEqualByComparingTo(car.limit());
    }

    @Test
    void nullPolicyIsRejected() {
        assertThatNullPointerException().isThrownBy(() -> checker.check(null, LocalDate.of(2026, 11, 20),
                IncidentType.HAIL, BigDecimal.TEN));
    }

    @Test
    void nullIncidentDateIsRejected() {
        assertThatNullPointerException().isThrownBy(() -> checker.check(car(), null, IncidentType.HAIL,
                BigDecimal.TEN));
    }

    @Test
    void nullIncidentTypeIsRejected() {
        assertThatNullPointerException().isThrownBy(() -> checker.check(car(), LocalDate.of(2026, 11, 20), null,
                BigDecimal.TEN));
    }

    @Test
    void nullClaimedAmountIsRejected() {
        assertThatNullPointerException().isThrownBy(() -> checker.check(car(), LocalDate.of(2026, 11, 20),
                IncidentType.HAIL, null));
    }
}
