package org.acme.claims.customerview;

import org.acme.api.claims.RetentionRisk;
import org.acme.api.claims.ValueTier;

import java.util.List;
import java.util.Objects;

import org.acme.claims.policy.PolicyType;

/**
 * What a customer is worth to Acme, so the adjuster sees what a denial might cost. It holds no health data.
 *
 * @param customerId    the customer id
 * @param productsHeld  the product types of the customer's policies
 * @param tenureYears   whole years since the customer signed their first contract
 * @param valueTier     what the customer is worth to Acme
 * @param retentionRisk how likely the customer is to leave
 * @param summary       the model's short explanation
 */
public record CustomerView(String customerId, List<PolicyType> productsHeld, int tenureYears, ValueTier valueTier,
                           RetentionRisk retentionRisk, String summary) {

    public CustomerView {
        Objects.requireNonNull(customerId, "customerId");
        Objects.requireNonNull(valueTier, "valueTier");
        Objects.requireNonNull(retentionRisk, "retentionRisk");
        Objects.requireNonNull(summary, "summary");
        productsHeld = productsHeld == null ? List.of() : List.copyOf(productsHeld);
    }
}
