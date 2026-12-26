package org.acme.claims.policy;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Typed;

import java.util.List;
import java.util.Optional;

/**
 * Answers policy lookups from the read tables kept up to date from the Policy topics (ADR 0013).
 */
@ApplicationScoped
@Typed(ViewPolicyService.class)
public class ViewPolicyService implements PolicyService {

    @Override
    public Optional<Policy> findPolicy(String policyNumber) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<Policy> policiesOf(String customerId) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Optional<Customer> findCustomer(String customerId) {
        throw new UnsupportedOperationException();
    }
}
