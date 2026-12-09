package org.acme.claims.customerview;

import java.time.Clock;
import java.util.Optional;

import dev.langchain4j.model.chat.ChatModel;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.claims.llm.LlmConfig;
import org.acme.claims.policy.PolicyService;

/**
 * {@link CustomerViewAgent} backed by the chat model.
 */
@ApplicationScoped
public class LlmCustomerViewAgent implements CustomerViewAgent {

    /**
     * Creates the agent.
     *
     * @param policyService source of the customer and policy data
     * @param chatModel     the model to call
     * @param config        LLM configuration, including the timeout
     * @param clock         the clock used to compute the tenure
     */
    public LlmCustomerViewAgent(PolicyService policyService, ChatModel chatModel, LlmConfig config, Clock clock) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Optional<CustomerView> describe(String customerId) {
        throw new UnsupportedOperationException();
    }
}
