package org.acme.claims.payments;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Test double for Payments: {@code pay} waits on a latch, and can ignore an interruption while it waits. It records
 * the payment only when {@link #recordPayment} is set.
 */
@Alternative
@ApplicationScoped
public class StuckPaymentService implements PaymentService {

    /**
     * Counted down by the test to let the payment go on.
     */
    static volatile CountDownLatch release = new CountDownLatch(1);

    /**
     * Counted down when a payment is waiting on {@link #release}.
     */
    static volatile CountDownLatch entered = new CountDownLatch(1);

    /**
     * Counted down when the waiting payment is interrupted.
     */
    static volatile CountDownLatch interrupted = new CountDownLatch(1);

    /**
     * Counted down when the payment step returns.
     */
    static volatile CountDownLatch returned = new CountDownLatch(1);

    /**
     * When true, the payment keeps waiting after an interruption.
     */
    static volatile boolean ignoreInterrupt;

    /**
     * When true, the payment is recorded with the fake Payments.
     */
    static volatile boolean recordPayment;

    /**
     * The thread of the last payment.
     */
    static volatile Thread thread;

    /**
     * How many times the answer of the bank was looked up.
     */
    static final AtomicInteger lookups = new AtomicInteger();

    private final FakePaymentService delegate;

    public StuckPaymentService(FakePaymentService delegate) {
        this.delegate = delegate;
    }

    /**
     * Puts the double back in its initial state. Releases a payment still held by an earlier test first, so its
     * thread ends and does not hold up the application's shutdown.
     */
    static void reset() {
        ignoreInterrupt = false;
        release.countDown();
        release = new CountDownLatch(1);
        entered = new CountDownLatch(1);
        interrupted = new CountDownLatch(1);
        returned = new CountDownLatch(1);
        recordPayment = false;
        thread = null;
        lookups.set(0);
    }

    @Override
    public boolean pay(String outboxId, UUID claimId, String policyNumber, BigDecimal amount, String currency) {
        // Read the latches once: a payment still held when the next test calls reset() must not wait on, or count
        // down, the latches of that next test.
        CountDownLatch release = StuckPaymentService.release;
        CountDownLatch interrupted = StuckPaymentService.interrupted;
        CountDownLatch returned = StuckPaymentService.returned;
        thread = Thread.currentThread();
        entered.countDown();
        boolean wasInterrupted = false;
        while (release.getCount() > 0) {
            try {
                release.await();
            } catch (InterruptedException e) {
                interrupted.countDown();
                if (!ignoreInterrupt) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted while holding the payment", e);
                }
                wasInterrupted = true;
            }
        }
        if (wasInterrupted) {
            Thread.currentThread().interrupt();
        }
        try {
            return recordPayment && delegate.pay(outboxId, claimId, policyNumber, amount, currency);
        } finally {
            returned.countDown();
        }
    }

    @Override
    public List<Payment> paymentsOf(UUID claimId) {
        lookups.incrementAndGet();
        return delegate.paymentsOf(claimId);
    }
}
