package org.acme.agentcall;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

/**
 * Checks at startup that {@code acme.agents.max-parallel-calls} is at least 1 (ADR 0014), so a wrong limit fails the
 * startup and not the first agent call.
 */
@ApplicationScoped
public class AgentCallLimitCheck {

    private final AgentCallConfig config;

    /**
     * Creates the check.
     *
     * @param config the agent call configuration
     */
    public AgentCallLimitCheck(AgentCallConfig config) {
        this.config = config;
    }

    /**
     * Fails the startup when the limit is lower than 1.
     *
     * @param event the startup event
     * @throws IllegalStateException when {@code acme.agents.max-parallel-calls} is lower than 1
     */
    void onStart(@Observes StartupEvent event) {
        AgentCallLimiter.check(config.maxParallelCalls());
    }
}
