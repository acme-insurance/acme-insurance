package org.acme.claims.messaging;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import jakarta.validation.constraints.Min;

import java.time.Duration;

/**
 * How the Kafka consumers of Claims try a message again after a temporary database failure. The total time of the
 * attempts must stay under {@code unprocessed-record-max-age.ms} of the channel.
 */
@ConfigMapping(prefix = "acme.claims.consumer-retry")
public interface ConsumerRetryConfig {

    /**
     * How many times a message is tried, the first attempt included.
     */
    @WithDefault("3")
    @Min(1)
    int maxAttempts();

    /**
     * The pause between two attempts.
     */
    @WithDefault("1s")
    Duration delay();
}
