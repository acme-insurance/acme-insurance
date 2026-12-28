package org.acme.agentcall;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

/**
 * Limits the agent calls that run at the same time in one instance (ADR 0014). A call waits for a slot before its
 * timeout starts.
 */
@ApplicationScoped
public class AgentCallLimiter {

    /**
     * Creates the limiter.
     *
     * @param config the agent call configuration
     * @throws IllegalStateException when {@code acme.agents.max-parallel-calls} is lower than 1
     */
    public AgentCallLimiter(AgentCallConfig config) {
        throw new UnsupportedOperationException();
    }

    /**
     * Makes the application create the limiter at startup, so a wrong limit fails the startup.
     *
     * @param event the startup event
     */
    void onStart(@Observes StartupEvent event) {
        throw new UnsupportedOperationException();
    }

    /**
     * Waits for a free slot.
     *
     * @throws InterruptedException when the thread is interrupted while it waits
     */
    public void acquire() throws InterruptedException {
        throw new UnsupportedOperationException();
    }

    /**
     * Gives a slot back.
     */
    public void release() {
        throw new UnsupportedOperationException();
    }

    /**
     * Returns the number of slots in use.
     *
     * @return the calls that run
     */
    public int running() {
        throw new UnsupportedOperationException();
    }

    /**
     * Returns the number of calls that wait for a slot.
     *
     * @return the calls that wait
     */
    public int waiting() {
        throw new UnsupportedOperationException();
    }
}
