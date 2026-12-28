package org.acme.claims.policy;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.acme.api.policy.CoverageRecord;
import org.acme.api.policy.CustomerRecord;
import org.acme.api.policy.PolicyRecord;

/**
 * Applies the change events of the Policy topics to the read tables, one transaction per event. An event with no key,
 * no value or no primary key makes the method throw, so that the consumer rejects it. The events never go in an
 * exception message or a log: they hold personal data.
 */
@ApplicationScoped
public class PolicyChanges {

    /**
     * Applies a policy change event.
     *
     * @param key   the Kafka key, {@code null} when the record has none
     * @param value the event, {@code null} when the record has none
     * @throws IllegalArgumentException when the event cannot be applied
     */
    @Transactional
    public void applyPolicy(String key, PolicyRecord value) {
        check(key, value);
        require(value.number());
        PolicyRow.apply(value);
    }

    /**
     * Applies a coverage change event.
     *
     * @param key   the Kafka key, {@code null} when the record has none
     * @param value the event, {@code null} when the record has none
     * @throws IllegalArgumentException when the event cannot be applied
     */
    @Transactional
    public void applyCoverage(String key, CoverageRecord value) {
        check(key, value);
        require(value.policyNumber());
        require(value.name());
        CoverageRow.apply(value);
    }

    /**
     * Applies a customer change event.
     *
     * @param key   the Kafka key, {@code null} when the record has none
     * @param value the event, {@code null} when the record has none
     * @throws IllegalArgumentException when the event cannot be applied
     */
    @Transactional
    public void applyCustomer(String key, CustomerRecord value) {
        check(key, value);
        require(value.id());
        CustomerRow.apply(value);
    }

    private static void check(String key, Object value) {
        if (key == null) {
            throw new IllegalArgumentException("The event has no key");
        }
        if (value == null) {
            throw new IllegalArgumentException("The event has no value");
        }
    }

    private static void require(String primaryKeyPart) {
        if (primaryKeyPart == null || primaryKeyPart.isBlank()) {
            throw new IllegalArgumentException("The event has no primary key");
        }
    }
}
