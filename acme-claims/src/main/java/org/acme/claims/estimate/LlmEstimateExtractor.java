package org.acme.claims.estimate;

import dev.langchain4j.model.chat.ChatModel;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.claims.llm.LlmConfig;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * {@link EstimateExtractor} backed by the chat model.
 */
@ApplicationScoped
public class LlmEstimateExtractor implements EstimateExtractor {

    private final ChatModel chatModel;
    private final LlmConfig config;
    private final ObjectMapper mapper = new ObjectMapper();

    /**
     * Creates the agent.
     *
     * @param chatModel the model to call
     * @param config LLM configuration, including the timeout
     */
    public LlmEstimateExtractor(ChatModel chatModel, LlmConfig config) {
        this.chatModel = chatModel;
        this.config = config;
    }

    @Override
    public ExtractedEstimate extract(String estimateText) {
        throw new UnsupportedOperationException();
    }
}
