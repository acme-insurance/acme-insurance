package org.acme.llm;

import java.util.Optional;

/**
 * The model of the agent that is calling the chat model on the current thread. An agent call, including a guardrail
 * reprompt, runs on the calling thread, so {@link AgentChatModel} reads the model of the scope the caller opened.
 */
public final class AgentModelScope implements AutoCloseable {

    private static final ThreadLocal<AgentModelScope> CURRENT = new ThreadLocal<>();

    private final AgentModelScope previous;
    private final String model;

    private AgentModelScope(AgentModelScope previous, String model) {
        this.previous = previous;
        this.model = model;
    }

    /**
     * Opens a scope on the current thread. Close it on the same thread.
     *
     * @param model the model the agent asks for
     * @return the new scope
     */
    public static AgentModelScope open(String model) {
        AgentModelScope scope = new AgentModelScope(CURRENT.get(), model);
        CURRENT.set(scope);
        return scope;
    }

    /**
     * Returns the model of the scope open on the current thread.
     *
     * @return the model, empty when no scope is open
     */
    public static Optional<String> current() {
        AgentModelScope scope = CURRENT.get();
        return scope == null ? Optional.empty() : Optional.of(scope.model);
    }

    @Override
    public void close() {
        if (previous == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(previous);
        }
    }
}
