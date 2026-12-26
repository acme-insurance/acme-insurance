package org.acme.claims.policy;

import jakarta.enterprise.context.ApplicationScoped;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Tells how fresh the read tables of the Policy view are (ADR 0013).
 */
@ApplicationScoped
public class PolicyFreshness {

    public PolicyFreshness(PolicyConfig config, Clock clock) {
    }

    /**
     * Gives the commit time of the last change applied to the row of a policy.
     *
     * @param policyNumber the policy number
     * @return the commit time, empty in {@code fake} mode or when the policy has no row
     */
    public Optional<Instant> commitTimeOf(String policyNumber) {
        throw new UnsupportedOperationException();
    }

    /**
     * Reports the freshness of the customer, policy and coverage tables, in this order.
     *
     * @return one entry per table
     */
    public List<TableFreshness> tables() {
        throw new UnsupportedOperationException();
    }
}
