package org.acme.crm.policy;

import java.time.LocalDate;
import java.util.List;

/**
 * The facts of one policy. No free text and no medical data.
 *
 * @param productType the product type
 * @param options the options of the policy, empty when it has none
 * @param startDate first day of the policy
 * @param endDate last day of the policy
 */
public record PolicyFacts(ProductType productType, List<PolicyOption> options, LocalDate startDate, LocalDate endDate) {

    public PolicyFacts {
        options = options == null ? List.of() : List.copyOf(options);
    }
}
