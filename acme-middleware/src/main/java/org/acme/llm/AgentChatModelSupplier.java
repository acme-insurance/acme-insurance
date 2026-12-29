package org.acme.llm;

import java.util.function.Supplier;

import dev.langchain4j.model.chat.ChatModel;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Gives an AI Service the chat model that names the model of its agent. Set it on every agent with
 * {@code @RegisterAiService(chatLanguageModelSupplier = AgentChatModelSupplier.class)}.
 */
@ApplicationScoped
public class AgentChatModelSupplier implements Supplier<ChatModel> {

    private final ChatModel model;

    /**
     * Creates the supplier.
     *
     * @param model the chat model of the application
     */
    public AgentChatModelSupplier(ChatModel model) {
        this.model = new AgentChatModel(model);
    }

    @Override
    public ChatModel get() {
        return model;
    }
}
