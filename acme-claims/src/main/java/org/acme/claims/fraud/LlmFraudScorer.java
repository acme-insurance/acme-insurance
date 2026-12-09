package org.acme.claims.fraud;

import dev.langchain4j.model.chat.ChatModel;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.claims.llm.LlmConfig;

/**
 * {@link FraudScorer} backed by the chat model.
 */
@ApplicationScoped
public class LlmFraudScorer implements FraudScorer {

    /**
     * Creates the agent.
     *
     * @param chatModel the model to call
     * @param config LLM configuration, including the timeout
     */
    public LlmFraudScorer(ChatModel chatModel, LlmConfig config) {
    }

    @Override
    public FraudAssessment score(FraudCase fraudCase) {
        throw new UnsupportedOperationException();
    }
}
