package org.acme.tokenusage;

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
    private String requestedModel;
    private String servedModel;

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

    /**
     * Keeps the model names of one model exchange in the scope open on the current thread. Does nothing without a
     * scope. The first name kept stays; a {@code null} or blank name is ignored.
     *
     * @param requested the model name of the request, may be {@code null}
     * @param served the model name of the response, may be {@code null}
     */
    static void reportModels(String requested, String served) {
        TokenUsageScope scope = CURRENT.get();
        if (scope != null) {
            scope.requestedModel = keep(scope.requestedModel, requested);
            scope.servedModel = keep(scope.servedModel, served);
        }
    }

    private static String keep(String kept, String reported) {
        return kept != null || reported == null || reported.isBlank() ? kept : reported;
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

    /**
     * Returns the model name of the first request.
     *
     * @return the name, or {@code null} when no request named a model
     */
    public String requestedModel() {
        return requestedModel;
    }

    /**
     * Returns the model name of the first response.
     *
     * @return the name, or {@code null} when no response named a model
     */
    public String servedModel() {
        return servedModel;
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
