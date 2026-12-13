package org.acme.claims.llm;

/**
 * Checks at startup that the call timeout leaves room for one guardrail reprompt.
 */
public final class LlmTimeoutCheck {

    private LlmTimeoutCheck() {
    }

    /**
     * Fails when {@code acme.llm.call-timeout} is lower than twice {@code acme.llm.timeout}.
     *
     * @param config the LLM configuration
     * @throws IllegalStateException when the call timeout is too low
     */
    public static void check(LlmConfig config) {
        throw new UnsupportedOperationException("Not implemented");
    }
}
