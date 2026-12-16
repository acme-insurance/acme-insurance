package org.acme.crm.policy;

import java.util.Optional;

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
}
