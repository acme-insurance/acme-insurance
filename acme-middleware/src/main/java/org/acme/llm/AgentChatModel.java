package org.acme.llm;

import java.util.List;
import java.util.Set;

import dev.langchain4j.model.chat.Capability;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import dev.langchain4j.model.chat.response.ChatResponse;

/**
 * Chat model of the agents. It names the model of the agent that is calling, from the {@link AgentModelScope} open on
 * the thread, in every request. Without a scope the request goes unchanged.
 */
public class AgentChatModel implements ChatModel {

    private final ChatModel delegate;

    /**
     * Creates the model.
     *
     * @param delegate the chat model that answers
     */
    public AgentChatModel(ChatModel delegate) {
        this.delegate = delegate;
    }

    @Override
    public ChatResponse chat(ChatRequest request) {
        return AgentModelScope.current()
                .map(model -> delegate.chat(request.toBuilder().modelName(model).build()))
                .orElseGet(() -> delegate.chat(request));
    }

    @Override
    public ChatResponse doChat(ChatRequest request) {
        return delegate.doChat(request);
    }

    @Override
    public ChatRequestParameters defaultRequestParameters() {
        return delegate.defaultRequestParameters();
    }

    @Override
    public List<ChatModelListener> listeners() {
        return delegate.listeners();
    }

    @Override
    public Set<Capability> supportedCapabilities() {
        return delegate.supportedCapabilities();
    }
}
