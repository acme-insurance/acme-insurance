package org.acme.claims.policy;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.Optional;

/**
 * In-process fake of the policy administration system, loaded from JSON sample files.
 */
@ApplicationScoped
public class FakePolicyService implements PolicyService {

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
