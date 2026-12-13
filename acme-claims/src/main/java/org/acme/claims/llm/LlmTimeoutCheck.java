package org.acme.claims.llm;

import java.time.Duration;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/**
 * Checks at startup that the call timeout leaves room for one guardrail reprompt (ADR 0006).
 */
@ApplicationScoped
public class LlmTimeoutCheck {

    private final LlmConfig config;

    /**
     * Creates the check.
     *
     * @param config the LLM configuration
     */
    @Inject
    public LlmTimeoutCheck(LlmConfig config) {
        this.config = config;
    }

    /**
     * Runs the check when the application starts.
     *
     * @param event the startup event
     */
    void onStart(@Observes StartupEvent event) {
        check(config);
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
