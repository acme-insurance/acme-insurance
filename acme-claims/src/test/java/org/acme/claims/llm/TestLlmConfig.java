package org.acme.claims.llm;

import java.time.Duration;

/**
 * Plain {@link LlmConfig} for unit tests that build agents by hand.
 *
 * @param timeout the model timeout
 * @param callTimeout the call timeout in seconds
 * @param modelName the model name
 */
public record TestLlmConfig(Duration timeout, int callTimeout, String modelName) implements LlmConfig {

    /**
     * Creates a configuration with the given timeout and a fixed model name.
     *
     * @param timeout the model timeout
     * @return the configuration
     */
    public static TestLlmConfig of(Duration timeout) {
        return new TestLlmConfig(timeout, (int) Math.max(1, (timeout.toMillis() * 2 + 999) / 1000), "test-model");
    }
}
