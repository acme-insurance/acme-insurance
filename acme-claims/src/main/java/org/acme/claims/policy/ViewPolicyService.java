package org.acme.claims.policy;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Typed;
import jakarta.transaction.Transactional;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Answers policy lookups from the read tables kept up to date from the Policy topics (ADR 0013). The read tables never
 * hold the medical notes, so {@link Policy#medicalNotes()} is always {@code null}.
 */
@ApplicationScoped
@Typed(ViewPolicyService.class)
public class ViewPolicyService implements PolicyService {

    @Override
    @Transactional
    public Optional<Policy> findPolicy(String policyNumber) {
        if (policyNumber == null) {
            return Optional.empty();
        }
        return PolicyRow.findByNumber(policyNumber).map(ViewPolicyService::toPolicy);
    }

    @Override
    @Transactional
    public List<Policy> policiesOf(String customerId) {
        if (customerId == null) {
            return List.of();
        }
        return PolicyRow.listForCustomer(customerId).stream().map(ViewPolicyService::toPolicy)
                .sorted(Comparator.comparing(Policy::number)).toList();
    }

    @Override
    @Transactional
    public Optional<Customer> findCustomer(String customerId) {
        if (customerId == null) {
            return Optional.empty();
        }
        return CustomerRow.findByCustomerId(customerId).map(row -> new Customer(row.customerId, row.firstName,
                row.lastName, row.customerSince));
    }

    private static Policy toPolicy(PolicyRow row) {
        List<Coverage> coverages = CoverageRow.listForPolicy(row.number).stream()
                .sorted(Comparator.comparing((CoverageRow cover) -> cover.since).thenComparing(cover -> cover.name))
                .map(cover -> new Coverage(cover.name, cover.since)).toList();
        return new Policy(row.number, row.customerId, typeOf(row), row.startDate, row.endDate,
                BigDecimal.valueOf(row.deductible), BigDecimal.valueOf(row.coverLimit), coverages, row.region, null);
    }

    private static PolicyType typeOf(PolicyRow row) {
        if (row.type == null) {
            throw new IllegalStateException("Policy " + row.number + " has no type in the read tables");
        }
        try {
            return PolicyType.valueOf(row.type);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Policy " + row.number + " has an unknown type in the read tables", e);
        }
    }
}
