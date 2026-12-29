package org.acme.llm;

import java.util.Set;

/**
 * Checks at startup that every {@code acme.llm.models.<agent>} setting names an agent of the application.
 */
public final class LlmModelCheck {

    private LlmModelCheck() {
    }

    /**
     * Fails when a setting names something that is not an agent.
     *
     * @param config the LLM configuration
     * @param agents the names of the agents of the application
     * @throws IllegalStateException naming the first unknown setting
     */
    public static void check(LlmConfig config, Set<String> agents) {
        throw new UnsupportedOperationException();
    }
}
