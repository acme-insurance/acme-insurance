package org.acme.claims.llm;

import java.time.Duration;

import io.smallrye.config.ConfigMapping;

/**
 * Configuration of the LLM calls made by the agents.
 */
@ConfigMapping(prefix = "acme.llm")
public interface LlmConfig {

    /**
     * Timeout applied to every call to the chat model.
     */
    Duration timeout();
}
