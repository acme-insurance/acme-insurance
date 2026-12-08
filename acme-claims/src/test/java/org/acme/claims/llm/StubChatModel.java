package org.acme.claims.llm;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

/**
 * Test double that replaces the OpenAI chat model: it never leaves the JVM.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class StubChatModel implements ChatModel {

    /**
     * Canned answer returned for every request.
     */
    public static final String ANSWER = "stubbed answer";

    @Override
    public ChatResponse doChat(ChatRequest request) {
        return ChatResponse.builder().aiMessage(AiMessage.from(ANSWER)).build();
    }
}
