package org.acme.api.claims;

import java.util.List;

/**
 * What the customer is worth to Acme, so the adjuster sees what a denial might cost.
 *
 * @param productsHeld the product types the customer holds, empty when none
 * @param tenureYears whole years since the customer signed their first contract
 * @param valueTier what the customer is worth: {@code LOW}, {@code MEDIUM} or {@code HIGH}
 * @param retentionRisk how likely the customer is to leave: {@code LOW}, {@code MEDIUM} or {@code HIGH}
 * @param summary the short explanation
 */
public record CustomerStep(List<String> productsHeld, int tenureYears, String valueTier, String retentionRisk,
        String summary) {

    /**
     * Makes the products immutable and never null.
     */
    public CustomerStep {
        productsHeld = productsHeld == null ? List.of() : List.copyOf(productsHeld);
    }
}
