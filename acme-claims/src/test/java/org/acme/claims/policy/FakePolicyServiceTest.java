package org.acme.claims.policy;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class FakePolicyServiceTest {

    @Inject
    PolicyService policyService;

    @Inject
    Instance<PolicyService> implementations;

    @Test
    void findPolicyReturnsMariesCarWithDeductibleLimitAndCoverageDates() {
        Policy car = policyService.findPolicy("CAR-2024-0042").orElseThrow();

        assertThat(car.type()).isEqualTo(PolicyType.CAR);
        assertThat(car.customerId()).isEqualTo("C-1001");
        assertThat(car.startDate()).isEqualTo(LocalDate.of(2024, 5, 1));
        assertThat(car.endDate()).isEqualTo(LocalDate.of(2027, 4, 30));
        assertThat(car.deductible()).isEqualByComparingTo(new BigDecimal("300"));
        assertThat(car.limit()).isEqualByComparingTo(new BigDecimal("18000"));
        assertThat(car.coverages()).containsExactly(
                new Coverage("THIRD_PARTY", LocalDate.of(2024, 5, 1)),
                new Coverage("COMPREHENSIVE", LocalDate.of(2026, 10, 30)));
    }

    @Test
    void policiesOfReturnsCarHomeAndLife() {
        List<Policy> policies = policyService.policiesOf("C-1001");

        assertThat(policies).extracting(Policy::number)
                .containsExactlyInAnyOrder("CAR-2024-0042", "HOME-2019-0117", "LIFE-2016-0008");
    }

    @Test
    void homeAndLifePoliciesHaveTheirSampleTerms() {
        Policy home = policyService.findPolicy("HOME-2019-0117").orElseThrow();
        Policy life = policyService.findPolicy("LIFE-2016-0008").orElseThrow();

        assertThat(home.deductible()).isEqualByComparingTo("500");
        assertThat(home.limit()).isEqualByComparingTo("350000");
        assertThat(home.coverages()).extracting(Coverage::name).containsExactly("FIRE", "WATER_DAMAGE", "STORM");
        assertThat(life.limit()).isEqualByComparingTo("200000");
        assertThat(life.deductible()).isEqualByComparingTo("0");
        assertThat(life.coverages()).containsExactly(new Coverage("DEATH", LocalDate.of(2016, 9, 1)));
    }

    @Test
    void unknownPolicyNumberReturnsEmptyOptional() {
        assertThat(policyService.findPolicy("NOPE-1")).isEmpty();
    }

    @Test
    void unknownCustomerReturnsEmptyListAndEmptyOptional() {
        assertThat(policyService.policiesOf("C-9999")).isNotNull().isEmpty();
        assertThat(policyService.findCustomer("C-9999")).isEmpty();
    }

    @Test
    void findPolicyWithNullReturnsEmptyOptional() {
        assertThat(policyService.findPolicy(null)).isEmpty();
    }

    @Test
    void findCustomerWithNullReturnsEmptyOptional() {
        assertThat(policyService.findCustomer(null)).isEmpty();
    }

    @Test
    void policiesOfWithNullReturnsEmptyListNotNull() {
        assertThat(policyService.policiesOf(null)).isNotNull().isEmpty();
    }

    @Test
    void findCustomerReturnsMarieWithCustomerSinceDate() {
        Customer marie = policyService.findCustomer("C-1001").orElseThrow();

        assertThat(marie.firstName()).isEqualTo("Marie");
        assertThat(marie.lastName()).isEqualTo("Laurent");
        assertThat(marie.customerSince()).isEqualTo(LocalDate.of(2014, 3, 1));
    }

    @Test
    void policyServiceResolvesToExactlyOneBeanWhichIsTheFake() {
        assertThat(implementations.stream().toList()).hasSize(1).first().isInstanceOf(FakePolicyService.class);
    }

    @Test
    void lifePolicyKeepsMedicalNotesButToStringRedactsThem() {
        Policy life = policyService.findPolicy("LIFE-2016-0008").orElseThrow();

        assertThat(life.medicalNotes()).isEqualTo("TEST DATA: treated hypertension, non-smoker");
        assertThat(life.toString()).doesNotContain("hypertension").contains("[REDACTED]");
    }
}
