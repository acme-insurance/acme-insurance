package org.acme.claims.payments;

import cloud.openworkflow.sdk.impl.lifecycle.TaskStartedEvent;
import cloud.openworkflow.sdk.impl.lifecycle.WorkflowExecutionListener;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Duration;

/**
 * Test double that holds the instance back before it registers the listener of the corrected IBAN, so the event of a
 * test always arrives first when {@code run} does not wait for the listener.
 */
@ApplicationScoped
public class ListenerRegistrationDelay implements WorkflowExecutionListener {

    private volatile Duration delay = Duration.ZERO;

    /**
     * Sets how long the instance waits before it registers the listener.
     *
     * @param delay the pause, zero for none
     */
    public void delayBy(Duration delay) {
        this.delay = delay;
    }

    @Override
    public void onTaskStarted(TaskStartedEvent event) {
        if (!"wait-for-correction".equals(event.taskContext().taskName()) || delay.isZero()) {
            return;
        }
        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
    }
}
