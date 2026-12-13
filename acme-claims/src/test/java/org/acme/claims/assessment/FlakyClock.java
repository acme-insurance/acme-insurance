package org.acme.claims.assessment;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Test double for the clock: the system clock, except that one chosen call can throw. The start of an assessment is
 * the only place that reads the clock after the recovery job has read it once, so this makes a start fail.
 */
@Alternative
@ApplicationScoped
public class FlakyClock extends Clock {

    /**
     * What the failing call throws. The message holds a fake personal value, to check that logs never copy it.
     */
    public static class ClockFailure extends IllegalStateException {
        public ClockFailure() {
            super("Marie Dupont, 12 rue des Lilas");
        }
    }

    private final Clock system = Clock.systemDefaultZone();
    private final AtomicInteger calls = new AtomicInteger();
    private volatile int failingCall = -1;

    /**
     * Makes the n-th call to {@link #instant()} from now on throw, counting from 1.
     *
     * @param n the number of the call that throws
     */
    public void failOnCall(int n) {
        calls.set(0);
        failingCall = n;
    }

    /**
     * Restores the system clock.
     */
    public void reset() {
        failingCall = -1;
    }

    @Override
    public ZoneId getZone() {
        return system.getZone();
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return system.withZone(zone);
    }

    @Override
    public Instant instant() {
        if (failingCall > 0 && calls.incrementAndGet() == failingCall) {
            throw new ClockFailure();
        }
        return system.instant();
    }
}
