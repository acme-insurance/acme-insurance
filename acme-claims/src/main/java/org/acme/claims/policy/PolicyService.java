package org.acme.claims.policy;

import java.util.List;
import java.util.Optional;

/**
 * Reads policies and policyholders from the policy administration system.
 */
public interface PolicyService {

    /**
     * Finds a policy by number.
     *
     * @param policyNumber the policy number
     * @return the policy, or empty when unknown
     */
    Optional<Policy> findPolicy(String policyNumber);

    /**
     * Lists the policies of a customer.
     *
     * @param customerId the customer id
     * @return the policies, empty when the customer is unknown
     */
    List<Policy> policiesOf(String customerId);

    /**
     * Finds a customer by id.
     *
     * @param customerId the customer id
     * @return the customer, or empty when unknown
     */
    Optional<Customer> findCustomer(String customerId);
}
