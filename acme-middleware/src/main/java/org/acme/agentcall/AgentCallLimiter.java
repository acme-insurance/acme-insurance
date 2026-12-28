package org.acme.agentcall;

import java.util.concurrent.Semaphore;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

/**
 * Limits the agent calls that run at the same time in one instance (ADR 0014). A call waits for a slot before its
 * timeout starts.
 */
@ApplicationScoped
public class AgentCallLimiter {

    private final int limit;
    private final Semaphore slots;

    /**
     * Creates the limiter.
     *
     * @param config the agent call configuration
     * @throws IllegalStateException when {@code acme.agents.max-parallel-calls} is lower than 1
     */
    public AgentCallLimiter(AgentCallConfig config) {
        int max = config.maxParallelCalls();
        if (max < 1) {
            throw new IllegalStateException("acme.agents.max-parallel-calls (" + max + ") must be at least 1");
        }
        this.limit = max;
        this.slots = new Semaphore(max, true);
    }

    /**
     * Makes the application create the limiter at startup, so a wrong limit fails the startup.
     *
     * @param event the startup event
     */
    void onStart(@Observes StartupEvent event) {
        // The observer makes the container create the bean, which checks the limit.
    }

    /**
     * Waits for a free slot.
     *
     * @throws InterruptedException when the thread is interrupted while it waits
     */
    public void acquire() throws InterruptedException {
        slots.acquire();
    }

    /**
     * Gives a slot back.
     */
    public void release() {
        slots.release();
    }

    /**
     * Returns the number of slots in use.
     *
     * @return the calls that run
     */
    public int running() {
        return limit - slots.availablePermits();
    }

    /**
     * Returns the number of calls that wait for a slot.
     *
     * @return the calls that wait
     */
    public int waiting() {
        return slots.getQueueLength();
    }
}
