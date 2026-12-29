package org.acme.llm;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import org.eclipse.microprofile.config.Config;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

/**
 * Checks at startup that the call timeout leaves room for one guardrail reprompt (ADR 0006), and that the limit of each
 * listed channel is above the longest model call.
 */
@ApplicationScoped
public class LlmTimeoutCheck {

    private static final String MAX_AGE_KEY = "throttled.unprocessed-record-max-age.ms";
    private static final long DEFAULT_MAX_AGE_MS = 60_000;

    private final LlmConfig config;
    private final Config runtimeConfig;

    /**
     * Creates the check.
     *
     * @param config the LLM configuration
     * @param runtimeConfig the application configuration, read for the channel limits
     */
    public LlmTimeoutCheck(LlmConfig config, Config runtimeConfig) {
        this.config = config;
        this.runtimeConfig = runtimeConfig;
    }

    /**
     * Runs the check when the application starts.
     *
     * @param event the startup event
     */
    void onStart(@Observes StartupEvent event) {
        check(config);
        check(config, runtimeConfig);
    }

    /**
     * Fails when a checked channel has a {@code throttled.unprocessed-record-max-age.ms} that is not above
     * {@code acme.llm.call-timeout} plus {@code acme.llm.timeout}. A channel without a limit has the connector default
     * of 60 s.
     *
     * @param config the LLM configuration
     * @param runtimeConfig the application configuration
     * @throws IllegalStateException when a limit is too low
     */
    public static void check(LlmConfig config, Config runtimeConfig) {
        Duration needed = Duration.ofSeconds(config.callTimeout()).plus(config.timeout());
        for (String channel : config.checkedChannels().orElse(List.of())) {
            String key = "mp.messaging.incoming." + channel + "." + MAX_AGE_KEY;
            Optional<Long> configured = runtimeConfig.getOptionalValue(key, Long.class);
            Duration limit = Duration.ofMillis(configured.orElse(DEFAULT_MAX_AGE_MS));
            if (limit.compareTo(needed) <= 0) {
                String reason = configured.isPresent() ? "is " + limit : "is not set, the connector default is " + limit;
                throw new IllegalStateException(key + " " + reason + ": it must be above acme.llm.call-timeout ("
                        + config.callTimeout() + " s) plus acme.llm.timeout (" + config.timeout() + "), " + needed
                        + ". Otherwise the connector closes the consumer of channel " + channel
                        + " while a model call hangs. Set " + key + " to a higher value.");
            }
        }
    }

    /**
     * Fails when {@code acme.llm.call-timeout} is lower than twice {@code acme.llm.timeout}.
     *
     * @param config the LLM configuration
     * @throws IllegalStateException when the call timeout is too low
     */
    public static void check(LlmConfig config) {
        Duration needed = config.timeout().multipliedBy(2);
        if (Duration.ofSeconds(config.callTimeout()).compareTo(needed) < 0) {
            throw new IllegalStateException("acme.llm.call-timeout (" + config.callTimeout()
                    + " s) must not be lower than twice acme.llm.timeout (" + config.timeout() + "): "
                    + "the call has room for the first answer and one guardrail reprompt");
        }
    }
}
