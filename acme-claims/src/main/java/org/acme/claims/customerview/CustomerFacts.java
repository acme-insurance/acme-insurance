package org.acme.claims.customerview;

import java.util.List;

/**
 * Derived facts about a customer, the only input of the customer view agent. It holds no name, identifier or
 * medical data.
 *
 * @param tenureYears the number of full years since the customer joined
 * @param policyCount the number of policies of the customer
 * @param policies    the product type and status of each policy
 */
public record CustomerFacts(int tenureYears, int policyCount, List<PolicyFacts> policies) {

    public CustomerFacts {
        policies = policies == null ? List.of() : List.copyOf(policies);
    }
}
