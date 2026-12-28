package org.acme.claims.customerview;

import java.util.Optional;
import java.util.UUID;

/**
 * Summarises what a customer is worth to Acme, from derived non-medical facts only.
 */
public interface CustomerViewer {

    /**
     * Describes a customer.
     *
     * @param claimId the id of the claim being assessed, the subject of the audit entry
     * @param customerId the customer id
     * @return the view, or empty when the customer is unknown (the model is then not called)
     * @throws org.acme.agentcall.AgentCallException if the model times out, fails or answers something unusable, or
     *         the call cannot be recorded
     */
    Optional<CustomerView> describe(UUID claimId, String customerId);
}
