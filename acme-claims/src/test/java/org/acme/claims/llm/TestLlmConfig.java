package org.acme.claims.llm;

import java.time.Duration;

/**
 * Plain {@link LlmConfig} for unit tests that build agents by hand.
 *
 * @param timeout the model timeout
 * @param modelName the model name
 */
public record TestLlmConfig(Duration timeout, String modelName) implements LlmConfig {

    /**
     * Creates a configuration with the given timeout and a fixed model name.
     *
     * @param timeout the model timeout
     * @return the configuration
     */
    public static TestLlmConfig of(Duration timeout) {
        return new TestLlmConfig(timeout, "test-model");
    }
}
