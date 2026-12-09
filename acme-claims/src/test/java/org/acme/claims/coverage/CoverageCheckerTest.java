package org.acme.claims.coverage;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.api.claims.IncidentType;
import org.acme.claims.policy.Policy;
import org.acme.claims.policy.PolicyService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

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
}
