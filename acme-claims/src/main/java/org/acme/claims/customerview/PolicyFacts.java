package org.acme.claims.customerview;

import java.util.Objects;

import org.acme.claims.policy.PolicyType;

/**
 * Derived facts about one policy. It holds no name, identifier or medical data.
 *
 * @param productType the product type of the policy
 * @param status      where the policy stands today
 */
public record PolicyFacts(PolicyType productType, PolicyStatus status) {

    public PolicyFacts {
        Objects.requireNonNull(productType, "productType");
        Objects.requireNonNull(status, "status");
    }
}
