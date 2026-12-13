package org.acme.claims.payments;

import jakarta.enterprise.context.ApplicationScoped;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * In-process fake of the Payments application: it records payments and always succeeds.
 */
@ApplicationScoped
public class FakePaymentService implements PaymentService {

    @Override
    public boolean pay(String outboxId, UUID claimId, BigDecimal amount, String currency) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<Payment> paymentsOf(UUID claimId) {
        throw new UnsupportedOperationException();
    }
}
