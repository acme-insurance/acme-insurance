package org.acme.claims.customerview;

import java.util.Optional;

/**
 * Summarises what a customer is worth to Acme, from derived non-medical facts only.
 */
public interface CustomerViewer {

    /**
     * Describes a customer.
     *
     * @param customerId the customer id
     * @return the view, or empty when the customer is unknown (the model is then not called)
     * @throws CustomerViewException if the model times out or its answer cannot be mapped
     */
    Optional<CustomerView> describe(String customerId);
}
