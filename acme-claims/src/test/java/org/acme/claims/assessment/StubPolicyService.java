package org.acme.claims.assessment;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import org.acme.claims.policy.Customer;
import org.acme.claims.policy.FakePolicyService;
import org.acme.claims.policy.Policy;
import org.acme.claims.policy.PolicyService;

import java.util.List;
import java.util.Optional;

/**
 * Test double for the policy service: it serves the sample policies, or the same policies without any coverage.
 */
@Alternative
@ApplicationScoped
public class StubPolicyService implements PolicyService {

    private final FakePolicyService sample;
    private volatile boolean denying;

    public StubPolicyService(FakePolicyService sample) {
        this.sample = sample;
    }

    /**
     * Strips the coverages of every policy served from now on, so no claim is covered.
     */
    public void denyCoverage() {
        throw new UnsupportedOperationException("not implemented");
    }

    /**
     * Restores the sample policies.
     */
    public void reset() {
        denying = false;
    }

    @Override
    public Optional<Policy> findPolicy(String policyNumber) {
        return sample.findPolicy(policyNumber);
    }

    @Override
    public List<Policy> policiesOf(String customerId) {
        return sample.policiesOf(customerId);
    }

    @Override
    public Optional<Customer> findCustomer(String customerId) {
        return sample.findCustomer(customerId);
    }
}
