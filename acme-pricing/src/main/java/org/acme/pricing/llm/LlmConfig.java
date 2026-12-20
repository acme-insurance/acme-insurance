package org.acme.pricing.llm;

import java.time.Duration;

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
     * Name of the chat model, recorded in the audit log. There is no default: a missing value fails the startup.
     */
    String modelName();
}
