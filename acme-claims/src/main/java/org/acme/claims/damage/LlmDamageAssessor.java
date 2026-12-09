package org.acme.claims.damage;

import java.util.List;

import dev.langchain4j.model.chat.ChatModel;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.claims.documents.Document;
import org.acme.claims.llm.LlmConfig;

/**
 * {@link DamageAssessor} backed by a chat model with image input.
 */
@ApplicationScoped
public class LlmDamageAssessor implements DamageAssessor {

    /**
     * Creates the agent.
     *
     * @param chatModel the model to call
     * @param config LLM configuration, including the timeout
     */
    public LlmDamageAssessor(ChatModel chatModel, LlmConfig config) {
    }

    @Override
    public DamageAssessment assess(String claimDescription, List<Document> photos) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
