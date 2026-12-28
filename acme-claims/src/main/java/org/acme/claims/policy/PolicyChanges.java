package org.acme.claims.policy;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.acme.api.policy.CoverageRecord;
import org.acme.api.policy.CustomerRecord;
import org.acme.api.policy.PolicyRecord;

/**
 * Applies the change events of the Policy topics to the read tables, one transaction per event.
 */
@ApplicationScoped
public class PolicyChanges {

    /**
     * Applies a policy change event.
     *
     * @param key   the Kafka key, {@code null} when the record has none
     * @param value the event, {@code null} when the record has none
     */
    @Transactional
    public void applyPolicy(String key, PolicyRecord value) {
        throw new UnsupportedOperationException();
    }

    /**
     * Applies a coverage change event.
     *
     * @param key   the Kafka key, {@code null} when the record has none
     * @param value the event, {@code null} when the record has none
     */
    @Transactional
    public void applyCoverage(String key, CoverageRecord value) {
        throw new UnsupportedOperationException();
    }

    /**
     * Applies a customer change event.
     *
     * @param key   the Kafka key, {@code null} when the record has none
     * @param value the event, {@code null} when the record has none
     */
    @Transactional
    public void applyCustomer(String key, CustomerRecord value) {
        throw new UnsupportedOperationException();
    }
}
