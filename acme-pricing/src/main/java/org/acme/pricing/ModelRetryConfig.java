package org.acme.pricing;

import java.time.Duration;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import jakarta.validation.constraints.Min;

/**
 * How the {@code claim-approved} consumer tries the risk agent again after a transient model error, such as a rate
 * limit. The message is not acknowledged meanwhile, so {@link ModelRetryCheck} keeps the age limit of the channel above
 * the total time of the attempts.
 */
@ConfigMapping(prefix = "acme.pricing.model-retry")
public interface ModelRetryConfig {

    /**
     * How many times the agent is called for one message, the first attempt included.
     */
    @WithDefault("3")
    @Min(1)
    int maxAttempts();

    /**
     * The pause between two attempts.
     */
    @WithDefault("10s")
    Duration delay();
}
