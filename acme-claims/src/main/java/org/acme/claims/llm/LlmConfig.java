package org.acme.claims.llm;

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
}
