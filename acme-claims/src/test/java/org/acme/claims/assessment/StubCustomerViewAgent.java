package org.acme.claims.assessment;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import org.acme.claims.customerview.CustomerView;
import org.acme.claims.customerview.CustomerViewAgent;
import org.acme.claims.customerview.RetentionRisk;
import org.acme.claims.customerview.ValueTier;
import org.acme.claims.policy.PolicyType;

import java.util.List;
import java.util.Optional;

/**
 * Test double for the customer view agent: a high-value view by default, an unknown customer, or a failure.
 */
@Alternative
@ApplicationScoped
public class StubCustomerViewAgent implements CustomerViewAgent {

    private volatile RuntimeException failure;
    private volatile boolean unknown;

    /**
     * Makes every following call throw.
     *
     * @param failure what to throw
     */
    public void failWith(RuntimeException failure) {
        this.failure = failure;
    }

    /**
     * Makes every following call answer an empty {@code Optional}.
     */
    public void unknownCustomer() {
        unknown = true;
    }

    /**
     * Restores the default behaviour.
     */
    public void reset() {
        failure = null;
        unknown = false;
    }

    @Override
    public Optional<CustomerView> describe(String customerId) {
        if (failure != null) {
            throw failure;
        }
        if (unknown) {
            return Optional.empty();
        }
        return Optional.of(new CustomerView(customerId, List.of(PolicyType.CAR, PolicyType.HOME, PolicyType.LIFE), 7,
                ValueTier.HIGH, RetentionRisk.MEDIUM, "Three contracts, long tenure."));
    }
}
