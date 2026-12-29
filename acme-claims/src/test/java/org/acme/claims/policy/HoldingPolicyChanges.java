package org.acme.claims.policy;

import jakarta.annotation.Priority;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Singleton;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;
import org.acme.api.policy.PolicyRecord;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Test double for {@link PolicyChanges}: the real implementation, except that it can hold the policy event with one
 * chosen key until the test releases it. It counts the policy calls that run at the same time, records the highest
 * count, and records the start and the end of every call in order. Unless the test armed it, it only observes. It is
 * a singleton so that it is not a client proxy.
 */
@Alternative
@Priority(1)
@Singleton
public class HoldingPolicyChanges extends PolicyChanges {

    private static final Duration DEFAULT_HELD_TIMEOUT = Duration.ofSeconds(30);

    private final AtomicInteger running = new AtomicInteger();
    private final AtomicInteger highest = new AtomicInteger();
    private final List<String> log = new ArrayList<>();
    private volatile String heldKey;
    private volatile String failingKey;
    private volatile CountDownLatch held = new CountDownLatch(1);
    private volatile CountDownLatch release = new CountDownLatch(1);

    /**
     * Clears the records, and holds the next policy event that has this key until {@link #release()}.
     *
     * @param key the Kafka key of the event to hold
     */
    public void holdEventWithKey(String key) {
        release();
        synchronized (log) {
            log.clear();
        }
        running.set(0);
        highest.set(0);
        held = new CountDownLatch(1);
        release = new CountDownLatch(1);
        heldKey = key;
    }

    /**
     * Makes the next policy event that has this key fail once with a database error.
     *
     * @param key the Kafka key of the event to fail
     */
    public void failEventWithKeyOnce(String key) {
        failingKey = key;
    }

    /**
     * Waits until the held event is being handled.
     */
    public void awaitHeld() throws InterruptedException {
        awaitHeld(DEFAULT_HELD_TIMEOUT);
    }

    /**
     * Waits until the held event is being handled, and fails if it does not arrive in time.
     *
     * @param timeout how long to wait for the held event
     */
    public void awaitHeld(Duration timeout) throws InterruptedException {
        if (!held.await(timeout.toNanos(), TimeUnit.NANOSECONDS)) {
            throw new AssertionError("The policy event with key '" + heldKey + "' did not reach the double within "
                    + timeout);
        }
    }

    /**
     * Whether the held event is being handled now.
     */
    public boolean isHolding() {
        return held.getCount() == 0 && release.getCount() > 0;
    }

    /**
     * Lets the held event go, and holds nothing from now on. Safe to call more than once.
     */
    public void release() {
        heldKey = null;
        release.countDown();
    }

    /**
     * The highest number of policy calls that ran at the same time since {@link #holdEventWithKey}.
     */
    public int highestConcurrency() {
        return highest.get();
    }

    /**
     * The starts and ends of the calls, in the order they happened, as {@code start:<key>} and {@code end:<key>}.
     */
    public List<String> log() {
        synchronized (log) {
            return List.copyOf(log);
        }
    }

    @Override
    @Transactional
    public void applyPolicy(String key, PolicyRecord value) {
        int now = running.incrementAndGet();
        highest.accumulateAndGet(now, Math::max);
        record("start:" + key);
        try {
            if (key != null && key.equals(heldKey)) {
                heldKey = null;
                held.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted while holding an event", e);
                }
            }
            if (key != null && key.equals(failingKey)) {
                failingKey = null;
                throw new PersistenceException("The database is down");
            }
            super.applyPolicy(key, value);
        } finally {
            record("end:" + key);
            running.decrementAndGet();
        }
    }

    private void record(String entry) {
        synchronized (log) {
            log.add(entry);
        }
    }
}
