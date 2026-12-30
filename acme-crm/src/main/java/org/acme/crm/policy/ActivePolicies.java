package org.acme.crm.policy;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * Reads the policies of a customer from the policy administration system. CRM uses an in-process fake (ADR 0005).
 */
public interface ActivePolicies {

    /**
     * Counts the policies of a customer that are in force today.
     *
     * @param customerId the customer id
     * @return the number of active policies, zero when the customer is unknown
     */
    int countActive(String customerId);

    /**
     * Reads the facts of one policy.
     *
     * @param policyNumber the policy number
     * @return the facts, empty when the number is unknown
     */
    Optional<PolicyFacts> findFacts(String policyNumber);

    /**
     * Counts the whole months from today to the end date of one policy.
     *
     * @param policyNumber the policy number
     * @return the number of whole months, empty when the number is unknown
     */
    OptionalInt monthsBeforeRenewal(String policyNumber);

    /**
     * Counts the whole years from the customer since date to today. The date is the one of the Policy
     * database, which can be older than any policy still listed.
     *
     * @param customerId the customer id
     * @return the number of whole years, empty when the customer is unknown
     */
    OptionalInt yearsAsCustomer(String customerId);
}
