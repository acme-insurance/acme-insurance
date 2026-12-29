package org.acme.claims.payments;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.persistence.PersistenceException;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Test double for Payments whose behaviour a test sets. By default it behaves like {@link FakePaymentService}. A
 * callback calls {@link #reset()} after each test.
 */
@Alternative
@ApplicationScoped
public class SwitchablePaymentService implements PaymentService {

    /**
     * What {@code pay} does.
     */
    enum Mode {
        /** Pays like the fake Payments. */
        NORMAL,
        /** Fails on every payment. */
        FAIL,
        /** Fails on every payment and on every lookup, as when the database is down. */
        FAIL_WITH_LOOKUP,
        /** Fails the first payment of a claim with a database error, then pays like the fake Payments. */
        FAIL_ONCE_DATABASE,
        /** Fails on every payment with a database error. */
        FAIL_DATABASE,
        /** Records the payment, then fails, as when a concurrent delivery wins the race. */
        RACED,
        /** Waits on {@link #release} before it pays. */
        HOLD
    }

    /**
     * What the double does now.
     */
    static volatile Mode mode = Mode.NORMAL;

    /**
     * Counted down by the test to let a held payment go on.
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
     * Counted down when a held payment returns.
     */
    static volatile CountDownLatch returned = new CountDownLatch(1);

    /**
     * When true, a held payment keeps waiting after an interruption.
     */
    static volatile boolean ignoreInterrupt;

    /**
     * When true, a held payment is recorded with the fake Payments once released.
     */
    static volatile boolean recordPayment;

    /**
     * The thread of the last held payment.
     */
    static volatile Thread thread;

    /**
     * How many times the payments of a claim were looked up.
     */
    static final AtomicInteger lookups = new AtomicInteger();

    private static final List<UUID> ATTEMPTS = new CopyOnWriteArrayList<>();

    private final FakePaymentService delegate;

    public SwitchablePaymentService(FakePaymentService delegate) {
        this.delegate = delegate;
    }

    /**
     * Puts the double back in its initial state. Releases a payment still held first, so its thread ends and does
     * not hold up the application's shutdown.
     */
    static void reset() {
        mode = Mode.NORMAL;
        ignoreInterrupt = false;
        recordPayment = false;
        release.countDown();
        release = new CountDownLatch(1);
        entered = new CountDownLatch(1);
        interrupted = new CountDownLatch(1);
        returned = new CountDownLatch(1);
        thread = null;
        lookups.set(0);
        ATTEMPTS.clear();
    }

    /**
     * Counts the payment requests received for a claim.
     *
     * @param claimId the claim id
     * @return the number of calls to {@code pay} for the claim
     */
    static long attemptsFor(UUID claimId) {
        return ATTEMPTS.stream().filter(claimId::equals).count();
    }

    @Override
    public boolean pay(String outboxId, UUID claimId, String policyNumber, BigDecimal amount, String currency) {
        ATTEMPTS.add(claimId);
        return switch (mode) {
            case NORMAL -> delegate.pay(outboxId, claimId, policyNumber, amount, currency);
            case FAIL, FAIL_WITH_LOOKUP -> throw new IllegalStateException("Payments cannot process the payment");
            case FAIL_ONCE_DATABASE -> {
                if (attemptsFor(claimId) == 1) {
                    throw new PersistenceException("The database is down");
                }
                yield delegate.pay(outboxId, claimId, policyNumber, amount, currency);
            }
            case FAIL_DATABASE -> throw new PersistenceException("The database is down");
            case RACED -> {
                boolean paid = delegate.pay(outboxId, claimId, policyNumber, amount, currency);
                // Only the delivery that lost the race fails. The run that follows finds the payment and returns.
                if (attemptsFor(claimId) == 1) {
                    throw new IllegalStateException("Unique constraint violated by a concurrent delivery");
                }
                yield paid;
            }
            case HOLD -> hold(outboxId, claimId, policyNumber, amount, currency);
        };
    }

    private boolean hold(String outboxId, UUID claimId, String policyNumber, BigDecimal amount, String currency) {
        // Read the latches once: a payment still held when the next test resets must not wait on, or count down,
        // the latches of that next test.
        CountDownLatch release = SwitchablePaymentService.release;
        CountDownLatch interrupted = SwitchablePaymentService.interrupted;
        CountDownLatch returned = SwitchablePaymentService.returned;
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
        if (mode == Mode.FAIL_WITH_LOOKUP) {
            throw new IllegalStateException("Payments cannot look up the payments");
        }
        return delegate.paymentsOf(claimId);
    }
}
