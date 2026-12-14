package org.acme.claims.payments;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Test double for Payments: it cannot process any payment.
 */
@Alternative
@ApplicationScoped
public class FailingPaymentService implements PaymentService {

    private final FakePaymentService delegate;

    public FailingPaymentService(FakePaymentService delegate) {
        this.delegate = delegate;
    }

    @Override
    public boolean pay(String outboxId, UUID claimId, String policyNumber, BigDecimal amount, String currency) {
        throw new IllegalStateException("Payments cannot process the payment");
    }

    @Override
    public List<Payment> paymentsOf(UUID claimId) {
        return delegate.paymentsOf(claimId);
    }
}
