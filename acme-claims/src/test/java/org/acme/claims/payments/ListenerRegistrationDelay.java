package org.acme.claims.payments;

import cloud.openworkflow.sdk.impl.lifecycle.TaskStartedEvent;
import cloud.openworkflow.sdk.impl.lifecycle.WorkflowExecutionListener;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;

/**
 * Test double that holds the instance back before it registers the listener of the corrected IBAN, so the event of a
 * test always arrives first when {@code run} does not wait for the listener.
 */
@ApplicationScoped
public class ListenerRegistrationDelay implements WorkflowExecutionListener {

    private volatile Duration delay = Duration.ZERO;
    private volatile CountDownLatch gate = new CountDownLatch(0);

    /**
     * Sets how long the instance waits before it registers the listener.
     *
     * @param delay the pause, zero for none
     */
    public void delayBy(Duration delay) {
        this.delay = delay;
    }

    /**
     * Holds every instance back before it registers its listener, until {@link #release()} is called.
     */
    public void hold() {
        gate = new CountDownLatch(1);
    }

    /**
     * Lets the held instances register their listener. Does nothing when none is held.
     */
    public void release() {
        gate.countDown();
    }

    @Override
    public void onTaskStarted(TaskStartedEvent event) {
        if (!"wait-for-correction".equals(event.taskContext().taskName())) {
            return;
        }
        try {
            gate.await();
            if (!delay.isZero()) {
                Thread.sleep(delay);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
    }
}
