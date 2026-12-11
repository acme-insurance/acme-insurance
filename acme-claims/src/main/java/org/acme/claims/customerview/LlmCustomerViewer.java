package org.acme.claims.customerview;

import java.util.Optional;

/**
 * {@link CustomerViewer} backed by the {@link CustomerViewAgent}.
 */
public class LlmCustomerViewer implements CustomerViewer {

    /**
     * Creates the viewer.
     *
     * @param policyService source of the customer and policy data
     * @param agent         the AI Service that calls the model
     * @param clock         the clock used to compute the tenure
     * @param config        LLM configuration, including the timeout
     * @param executor      the executor running the model call
     */
    public LlmCustomerViewer(org.acme.claims.policy.PolicyService policyService, CustomerViewAgent agent,
            java.time.Clock clock, org.acme.claims.llm.LlmConfig config,
            java.util.concurrent.ExecutorService executor) {
    }

    @Override
    public Optional<CustomerView> describe(String customerId) {
        throw new UnsupportedOperationException();
    }
}
