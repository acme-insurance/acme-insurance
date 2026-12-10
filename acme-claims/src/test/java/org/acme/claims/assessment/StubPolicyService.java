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
        denying = true;
    }

    /**
     * Restores the sample policies.
     */
    public void reset() {
        denying = false;
    }

    @Override
    public Optional<Policy> findPolicy(String policyNumber) {
        return sample.findPolicy(policyNumber).map(this::served);
    }

    @Override
    public List<Policy> policiesOf(String customerId) {
        return sample.policiesOf(customerId).stream().map(this::served).toList();
    }

    @Override
    public Optional<Customer> findCustomer(String customerId) {
        return sample.findCustomer(customerId);
    }

    private Policy served(Policy policy) {
        if (!denying) {
            return policy;
        }
        return new Policy(policy.number(), policy.customerId(), policy.type(), policy.startDate(), policy.endDate(),
                policy.deductible(), policy.limit(), List.of(), policy.medicalNotes());
    }
}
