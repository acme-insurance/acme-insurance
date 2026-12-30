package org.acme.llm;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Configuration of the LLM calls made by the agents.
 */
@ConfigMapping(prefix = "acme.llm")
public interface LlmConfig {

    /**
     * Timeout applied to every call to the chat model.
     */
    @WithDefault("30s")
    Duration timeout();

    /**
     * Budget of a whole agent call, in seconds, guardrail reprompts included. It must not be lower than twice
     * {@link #timeout()}: the first answer and one reprompt.
     */
    @WithDefault("60")
    int callTimeout();

    /**
     * Names of the incoming channels whose consumer calls the model. For each one, the application fails to start
     * unless {@code mp.messaging.incoming.<channel>.throttled.unprocessed-record-max-age.ms} (60 s when not set) is above
     * {@link #callTimeout()} plus {@link #timeout()}. Not set by default, which checks nothing.
     */
    Optional<List<String>> checkedChannels();

    /**
     * Name of the chat model, recorded in the audit log. There is no default: a missing value fails the startup.
     */
    String modelName();

    /**
     * The model of each agent, by agent name: {@code acme.llm.models.<agent>}, for example
     * {@code acme.llm.models.FraudAgent}. An agent without an entry uses {@link #modelName()}. {@link LlmModelCheck}
     * fails the startup when a name is not an agent of the application.
     */
    Map<String, String> models();

    /**
     * Prices per model, by model name: {@code acme.llm.prices."<model>".input-per-million}. A model without an entry
     * has no price.
     */
    Map<String, ModelPrice> prices();

    /**
     * The price of a model in EUR per million tokens.
     */
    interface ModelPrice {

        /**
         * EUR per million input tokens, at least 0.
         */
        BigDecimal inputPerMillion();

        /**
         * EUR per million output tokens, at least 0.
         */
        BigDecimal outputPerMillion();
    }
}
