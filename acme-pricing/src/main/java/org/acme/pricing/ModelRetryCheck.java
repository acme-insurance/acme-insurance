package org.acme.pricing;

import java.time.Duration;
import java.util.Optional;

import org.acme.llm.LlmConfig;
import org.eclipse.microprofile.config.Config;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

/**
 * Checks at startup that the age limit of {@code claim-approved} covers every attempt of the risk agent.
 */
@ApplicationScoped
public class ModelRetryCheck {

    private static final String AGE_KEY = "mp.messaging.incoming.claim-approved.throttled.unprocessed-record-max-age.ms";
    private static final long DEFAULT_MAX_AGE_MS = 60_000;

    private final ModelRetryConfig retry;
    private final LlmConfig llm;
    private final Config runtimeConfig;

    /**
     * Creates the check.
     *
     * @param retry the retry settings
     * @param llm the LLM configuration, read for the call timeout
     * @param runtimeConfig the application configuration, read for the age limit of the channel
     */
    public ModelRetryCheck(ModelRetryConfig retry, LlmConfig llm, Config runtimeConfig) {
        this.retry = retry;
        this.llm = llm;
        this.runtimeConfig = runtimeConfig;
    }

    /**
     * Runs the check when the application starts.
     *
     * @param event the startup event
     */
    void onStart(@Observes StartupEvent event) {
        Optional<Long> configured = runtimeConfig.getOptionalValue(AGE_KEY, Long.class);
        check(retry.maxAttempts(), retry.delay(), Duration.ofSeconds(llm.callTimeout()),
                Duration.ofMillis(configured.orElse(DEFAULT_MAX_AGE_MS)));
    }

    /**
     * Fails when the age limit is not above {@code maxAttempts} calls of {@code callTimeout} plus the pauses.
     *
     * @param maxAttempts the attempts, the first one included
     * @param delay the pause between two attempts
     * @param callTimeout the budget of one agent call
     * @param ageLimit the age limit of the unprocessed records of the channel
     * @throws IllegalStateException naming the settings, when the limit is too low
     */
    public static void check(int maxAttempts, Duration delay, Duration callTimeout, Duration ageLimit) {
        Duration needed = callTimeout.multipliedBy(maxAttempts).plus(delay.multipliedBy(maxAttempts - 1L));
        if (ageLimit.compareTo(needed) <= 0) {
            throw new IllegalStateException(AGE_KEY + " is " + ageLimit + ": it must be above " + needed
                    + ", which is acme.pricing.model-retry.max-attempts (" + maxAttempts + ") times acme.llm.call-timeout ("
                    + callTimeout + ") plus the pauses of acme.pricing.model-retry.delay (" + delay
                    + "). Otherwise the connector closes the consumer while the agent is tried again. "
                    + "Raise the age limit, or lower the attempts, the delay or the call timeout.");
        }
    }
}
