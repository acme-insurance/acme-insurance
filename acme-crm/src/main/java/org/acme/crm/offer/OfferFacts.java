package org.acme.crm.offer;

/**
 * The typed facts the offer agent receives. No name, no identifier and no medical data.
 *
 * @param productType the insurance product, for example {@code HOME} or {@code MOTOR}
 * @param yearsAsCustomer how many years the customer has been with Acme
 * @param monthsBeforeRenewal how many months remain before the renewal of the policy
 */
public record OfferFacts(String productType, int yearsAsCustomer, int monthsBeforeRenewal) {
}
