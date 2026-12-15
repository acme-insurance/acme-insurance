package org.acme.claims.payments;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;

/**
 * Test double for Payments: {@code pay} waits on a latch before it records the payment.
 */
@Alternative
@ApplicationScoped
public class HeldPaymentService implements PaymentService {

    /**
     * Counted down by the test to let the payment go on.
     */
    static volatile CountDownLatch release = new CountDownLatch(1);

    /**
     * Counted down when a payment is waiting on {@link #release}.
     */
    static volatile CountDownLatch entered = new CountDownLatch(1);

    private final FakePaymentService delegate;

    public HeldPaymentService(FakePaymentService delegate) {
        this.delegate = delegate;
    }

    @Override
    public boolean pay(String outboxId, UUID claimId, String policyNumber, BigDecimal amount, String currency) {
        entered.countDown();
        try {
            release.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while holding the payment", e);
        }
        return delegate.pay(outboxId, claimId, policyNumber, amount, currency);
    }

    @Override
    public List<Payment> paymentsOf(UUID claimId) {
        return delegate.paymentsOf(claimId);
    }
}
