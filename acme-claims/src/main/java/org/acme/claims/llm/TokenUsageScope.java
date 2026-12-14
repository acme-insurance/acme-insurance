package org.acme.claims.llm;

import dev.langchain4j.model.output.TokenUsage;

/**
 * Adds up the token usage of the chat model requests made on the current thread while the scope is open. An agent
 * call, including a guardrail reprompt, runs on the calling thread, so its requests all land in the scope the caller
 * opened. {@link TokenUsageListener} feeds the scope.
 */
public final class TokenUsageScope implements AutoCloseable {

    private static final ThreadLocal<TokenUsageScope> CURRENT = new ThreadLocal<>();

    private final TokenUsageScope previous;
    private Integer inputTokens;
    private Integer outputTokens;

    private TokenUsageScope(TokenUsageScope previous) {
        this.previous = previous;
    }

    /**
     * Opens a scope on the current thread. Close it on the same thread.
     *
     * @return the new scope
     */
    public static TokenUsageScope open() {
        TokenUsageScope scope = new TokenUsageScope(CURRENT.get());
        CURRENT.set(scope);
        return scope;
    }

    /**
     * Adds the usage of one model response to the scope open on the current thread. Does nothing without a scope or
     * without usage.
     *
     * @param usage the usage the model reported, may be {@code null}
     */
    static void report(TokenUsage usage) {
        TokenUsageScope scope = CURRENT.get();
        if (scope != null && usage != null) {
            scope.inputTokens = sum(scope.inputTokens, usage.inputTokenCount());
            scope.outputTokens = sum(scope.outputTokens, usage.outputTokenCount());
        }
    }

    private static Integer sum(Integer total, Integer reported) {
        if (reported == null) {
            return total;
        }
        return total == null ? reported : total + reported;
    }

    /**
     * Returns what the model reported so far.
     *
     * @return the usage, or {@code null} when no response reported any
     */
    public TokenUsageDetails usage() {
        return inputTokens == null && outputTokens == null ? null : new TokenUsageDetails(inputTokens, outputTokens);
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
