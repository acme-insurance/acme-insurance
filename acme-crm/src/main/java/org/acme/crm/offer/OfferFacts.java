package org.acme.crm.offer;

import org.acme.crm.policy.ProductType;

/**
 * The typed facts the offer agent receives. No name, no identifier and no medical data.
 *
 * @param productType the insurance product, for example {@link ProductType}
 * @param yearsAsCustomer how many years the customer has been with Acme
 * @param monthsBeforeRenewal how many months remain before the renewal of the policy
 */
public record OfferFacts(ProductType productType, int yearsAsCustomer, int monthsBeforeRenewal) {

    /**
     * Checks the facts: a product is required and the durations are not negative.
     */
    public OfferFacts {
        if (productType == null) {
            throw new IllegalArgumentException("productType is required");
        }
        if (yearsAsCustomer < 0) {
            throw new IllegalArgumentException("yearsAsCustomer must not be negative");
        }
        if (monthsBeforeRenewal < 0) {
            throw new IllegalArgumentException("monthsBeforeRenewal must not be negative");
        }
    }
}
