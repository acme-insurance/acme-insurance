package org.acme.claims.assessment;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import org.acme.claims.estimate.EstimateExtractor;
import org.acme.claims.estimate.EstimateLineItem;
import org.acme.claims.estimate.ExtractedEstimate;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Test double for the estimate agent: Marie's estimate by default, or a failure, or a wait on a gate.
 */
@Alternative
@ApplicationScoped
public class StubEstimateExtractor implements EstimateExtractor {

    /**
     * Marie's estimate: 5,100.00 EUR.
     */
    public static final ExtractedEstimate MARIE = new ExtractedEstimate("Carrosserie Martin", "AB-123-CD",
            List.of(new EstimateLineItem("Paintless dent repair, roof", new BigDecimal("1450.00")),
                    new EstimateLineItem("Paintless dent repair, hood", new BigDecimal("1150.00")),
                    new EstimateLineItem("Windscreen replacement", new BigDecimal("1300.00")),
                    new EstimateLineItem("Labour (14 h)", new BigDecimal("1200.00"))),
            new BigDecimal("5100.00"), "EUR", true);

    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicInteger running = new AtomicInteger();
    private final AtomicInteger peak = new AtomicInteger();
    private volatile RuntimeException failure;
    private volatile CountDownLatch gate;
    private volatile ExtractedEstimate answer = MARIE;

    /**
     * Makes every following call throw.
     *
     * @param failure what to throw
     */
    public void failWith(RuntimeException failure) {
        this.failure = failure;
    }

    /**
     * Makes every following call answer the given estimate.
     *
     * @param answer what to answer
     */
    public void respondWith(ExtractedEstimate answer) {
        this.answer = answer;
    }

    /**
     * Makes every following call wait until the gate opens, at most ten seconds.
     *
     * @param gate the latch that opens the gate
     */
    public void waitFor(CountDownLatch gate) {
        this.gate = gate;
    }

    /**
     * Counts the calls since the last reset.
     *
     * @return the number of calls
     */
    public int calls() {
        return calls.get();
    }

    /**
     * The most calls that ran at the same time since the last reset.
     *
     * @return the peak number of simultaneous calls
     */
    public int peak() {
        return peak.get();
    }

    /**
     * Restores the default behaviour.
     */
    public void reset() {
        failure = null;
        gate = null;
        answer = MARIE;
        calls.set(0);
        peak.set(0);
    }

    @Override
    public ExtractedEstimate extract(UUID claimId, String estimateText) {
        calls.incrementAndGet();
        peak.accumulateAndGet(running.incrementAndGet(), Math::max);
        try {
            return answer();
        } finally {
            running.decrementAndGet();
        }
    }

    private ExtractedEstimate answer() {
        CountDownLatch waiting = gate;
        if (waiting != null) {
            try {
                if (!waiting.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("The gate was never opened");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
        if (failure != null) {
            throw failure;
        }
        return answer;
    }
}
