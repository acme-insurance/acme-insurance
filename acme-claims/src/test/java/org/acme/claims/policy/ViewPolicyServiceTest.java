package org.acme.claims.policy;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link ViewPolicyService} reads Marie's facts from the read tables. Every test uses its own ids.
 */
@QuarkusTest
class ViewPolicyServiceTest {

    @Inject
    ViewPolicyService view;

    /**
     * AC1: no bad-type row is left in the database once the tests of this class are done.
     */
    @AfterAll
    static void noBadTypeRowIsLeft() {
        long left = QuarkusTransaction.requiringNew().call(() -> PolicyRow.count("number like ?1", "BAD-%"));
        assertThat(left).isZero();
    }

    private static String seedMarie(String suffix) {
        String customerId = "C-" + suffix;
        String number = "CAR-" + suffix;
        QuarkusTransaction.requiringNew().run(() -> {
            CustomerRow customer = new CustomerRow();
            customer.customerId = customerId;
            customer.firstName = "Marie";
            customer.lastName = "Laurent";
            customer.customerSince = LocalDate.of(2014, 3, 1);
            customer.sourceLsn = 1;
            customer.persist();
            PolicyRow policy = new PolicyRow();
            policy.number = number;
            policy.customerId = customerId;
            policy.type = "CAR";
            policy.region = "FR-69";
            policy.startDate = LocalDate.of(2024, 5, 1);
            policy.endDate = LocalDate.of(2027, 4, 30);
            policy.deductible = 300;
            policy.coverLimit = 18000;
            policy.sourceLsn = 1;
            policy.persist();
            cover(number, "THIRD_PARTY", LocalDate.of(2024, 5, 1));
            cover(number, "COMPREHENSIVE", LocalDate.of(2026, 10, 30));
        });
        return number;
    }

    private static void cover(String number, String name, LocalDate since) {
        CoverageRow row = new CoverageRow();
        row.policyNumber = number;
        row.name = name;
        row.since = since;
        row.sourceLsn = 1;
        row.persist();
    }

    @Test
    void ac1MariePolicyHasBothCoveragesAndNoMedicalNotes() {
        String number = seedMarie(UUID.randomUUID().toString());

        Policy policy = view.findPolicy(number).orElseThrow();

        assertThat(policy.type()).isEqualTo(PolicyType.CAR);
        assertThat(policy.region()).isEqualTo("FR-69");
        assertThat(policy.deductible()).isEqualByComparingTo(new BigDecimal("300"));
        assertThat(policy.limit()).isEqualByComparingTo(new BigDecimal("18000"));
        assertThat(policy.coverages()).containsExactly(
                new Coverage("THIRD_PARTY", LocalDate.of(2024, 5, 1)),
                new Coverage("COMPREHENSIVE", LocalDate.of(2026, 10, 30)));
        assertThat(policy.medicalNotes()).isNull();
    }

    @Test
    void ac1TheCustomerAndHerPoliciesAreRead() {
        String suffix = UUID.randomUUID().toString();
        String number = seedMarie(suffix);

        assertThat(view.findCustomer("C-" + suffix)).hasValueSatisfying(customer -> {
            assertThat(customer.firstName()).isEqualTo("Marie");
            assertThat(customer.customerSince()).isEqualTo(LocalDate.of(2014, 3, 1));
        });
        assertThat(view.policiesOf("C-" + suffix)).extracting(Policy::number).containsExactly(number);
    }

    @Test
    void anUnknownPolicyOrCustomerIsEmpty() {
        assertThat(view.findPolicy("NOPE-" + UUID.randomUUID())).isEmpty();
        assertThat(view.findCustomer("C-" + UUID.randomUUID())).isEmpty();
        assertThat(view.policiesOf("C-" + UUID.randomUUID())).isEmpty();
    }

    @Test
    void ac2APolicyWhoseCoverageWasRemovedIsReturnedWithoutIt() {
        String number = seedMarie(UUID.randomUUID().toString());
        assertThat(view.findPolicy(number).orElseThrow().coverages()).hasSize(2);

        QuarkusTransaction.requiringNew().run(
                () -> CoverageRow.findByKey(number, "COMPREHENSIVE").orElseThrow().delete());

        assertThat(view.findPolicy(number).orElseThrow().coverages()).containsExactly(
                new Coverage("THIRD_PARTY", LocalDate.of(2024, 5, 1)));
    }

    private static final List<String> seededOfType = new ArrayList<>();

    @AfterEach
    void deleteSeededPolicies() {
        List<String> numbers = List.copyOf(seededOfType);
        seededOfType.clear();
        QuarkusTransaction.requiringNew().run(() -> numbers.forEach(number -> PolicyRow.delete("number", number)));
    }

    private static String seedPolicyOfType(String suffix, String type) {
        String customerId = "C-" + suffix;
        String number = "BAD-" + suffix;
        QuarkusTransaction.requiringNew().run(() -> {
            PolicyRow policy = new PolicyRow();
            policy.number = number;
            policy.customerId = customerId;
            policy.type = type;
            policy.region = "FR-69";
            policy.startDate = LocalDate.of(2024, 5, 1);
            policy.endDate = LocalDate.of(2027, 4, 30);
            policy.deductible = 300;
            policy.coverLimit = 18000;
            policy.sourceLsn = 1;
            policy.persist();
        });
        seededOfType.add(number);
        return number;
    }

    @Test
    void ac1ANullTypeNamesThePolicyNumber() {
        String number = seedPolicyOfType(UUID.randomUUID().toString(), null);

        assertThatThrownBy(() -> view.findPolicy(number))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(number);
    }

    @Test
    void ac2AnUnknownTypeNamesThePolicyNumber() {
        String suffix = UUID.randomUUID().toString();
        String number = seedPolicyOfType(suffix, "SPACESHIP");

        assertThatThrownBy(() -> view.policiesOf("C-" + suffix))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(number);
    }

    @Test
    void ac3AValidTypeIsStillReturned() {
        String number = seedPolicyOfType(UUID.randomUUID().toString(), "HOME");

        assertThat(view.findPolicy(number).orElseThrow().type()).isEqualTo(PolicyType.HOME);
    }
}
