package org.acme.claims.payments;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Test double for Payments: a concurrent delivery records the payment, then this call fails on the unique constraint.
 */
@Alternative
@ApplicationScoped
public class RacedPaymentService implements PaymentService {

    private final FakePaymentService delegate;

    public RacedPaymentService(FakePaymentService delegate) {
        this.delegate = delegate;
    }

    @Override
    public boolean pay(String outboxId, UUID claimId, String policyNumber, BigDecimal amount, String currency) {
        delegate.pay(outboxId, claimId, policyNumber, amount, currency);
        throw new IllegalStateException("Unique constraint violated by a concurrent delivery");
    }

    @Override
    public List<Payment> paymentsOf(UUID claimId) {
        return delegate.paymentsOf(claimId);
    }
}
