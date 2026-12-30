package org.acme.llm;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Plain {@link LlmConfig} for unit tests that build agents by hand.
 *
 * @param timeout the model timeout
 * @param callTimeout the call timeout in seconds
 * @param modelName the model name
 * @param prices the prices per model
 * @param checkedChannels the channels whose limit is checked
 * @param models the model of each agent
 */
public record TestLlmConfig(Duration timeout, int callTimeout, String modelName,
        Map<String, ModelPrice> prices, Optional<List<String>> checkedChannels, Map<String, String> models)
        implements LlmConfig {

    /**
     * Creates a configuration without checked channels.
     *
     * @param timeout the model timeout
     * @param callTimeout the call timeout in seconds
     * @param modelName the model name
     * @param prices the prices per model
     */
    public TestLlmConfig(Duration timeout, int callTimeout, String modelName, Map<String, ModelPrice> prices) {
        this(timeout, callTimeout, modelName, prices, Optional.empty());
    }

    /**
     * Creates a configuration without a model per agent.
     *
     * @param timeout the model timeout
     * @param callTimeout the call timeout in seconds
     * @param modelName the model name
     * @param prices the prices per model
     * @param checkedChannels the channels whose limit is checked
     */
    public TestLlmConfig(Duration timeout, int callTimeout, String modelName, Map<String, ModelPrice> prices,
            Optional<List<String>> checkedChannels) {
        this(timeout, callTimeout, modelName, prices, checkedChannels, Map.of());
    }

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
