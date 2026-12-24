package org.acme.llm;

import java.time.Duration;
import java.util.Map;

/**
 * Plain {@link LlmConfig} for unit tests that build agents by hand.
 *
 * @param timeout the model timeout
 * @param callTimeout the call timeout in seconds
 * @param modelName the model name
 * @param prices the prices per model
 */
public record TestLlmConfig(Duration timeout, int callTimeout, String modelName,
        Map<String, ModelPrice> prices) implements LlmConfig {

    /**
     * Creates a configuration without prices.
     *
     * @param timeout the model timeout
     * @param callTimeout the call timeout in seconds
     * @param modelName the model name
     */
    public TestLlmConfig(Duration timeout, int callTimeout, String modelName) {
        this(timeout, callTimeout, modelName, Map.of());
    }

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
