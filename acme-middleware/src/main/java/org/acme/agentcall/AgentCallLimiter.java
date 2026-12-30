package org.acme.agentcall;

import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.enterprise.context.ApplicationScoped;

/**
 * Limits the agent calls that run at the same time in one instance (ADR 0014). A call waits for a slot before its
 * timeout starts.
 */
@ApplicationScoped
public class AgentCallLimiter {

    private final int limit;
    private final Semaphore slots;
    private final int lowLimit;
    private final AtomicInteger lowRunning = new AtomicInteger();

    /**
     * Creates the limiter.
     *
     * @param config the agent call configuration
     * @throws IllegalStateException when {@code acme.agents.max-parallel-calls} is lower than 1
     */
    public AgentCallLimiter(AgentCallConfig config) {
        int max = config.maxParallelCalls();
        check(max);
        this.limit = max;
        int low = config.lowPriorityMaxParallelCalls();
        if (low < 0) {
            throw new IllegalStateException("acme.agents.low-priority-max-parallel-calls (" + low
                    + ") must not be negative");
        }
        // The default of 2 must not break an application whose limit is lower: low-priority calls never exceed it.
        this.lowLimit = Math.min(low, max);
        this.slots = new Semaphore(max, true);
    }

    /**
     * Fails when the limit is lower than 1.
     *
     * @param max the configured limit
     * @throws IllegalStateException when the limit is lower than 1
     */
    static void check(int max) {
        if (max < 1) {
            throw new IllegalStateException("acme.agents.max-parallel-calls (" + max + ") must be at least 1");
        }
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

    /**
     * Takes a slot for a low-priority call without waiting.
     *
     * @return whether the call got a slot
     */
    public boolean tryAcquireLow() {
        int running;
        do {
            running = lowRunning.get();
            if (running >= lowLimit) {
                return false;
            }
        } while (!lowRunning.compareAndSet(running, running + 1));
        boolean acquired = false;
        try {
            // The timed form honors the queue: a free slot goes to a waiting call first.
            acquired = slots.tryAcquire(0, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            if (!acquired) {
                lowRunning.decrementAndGet();
            }
        }
        return acquired;
    }

    /**
     * Gives back the slot of a low-priority call.
     */
    public void releaseLow() {
        lowRunning.decrementAndGet();
        slots.release();
    }
}
