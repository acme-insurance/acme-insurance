package org.acme.claims.payments;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Test double for Payments: the payment fails and so does the lookup of the payments of a claim, as when the database
 * is down.
 */
@Alternative
@ApplicationScoped
public class LookupFailingPaymentService implements PaymentService {

    @Override
    public boolean pay(String outboxId, UUID claimId, BigDecimal amount, String currency) {
        throw new IllegalStateException("Payments cannot process the payment");
    }

    @Override
    public List<Payment> paymentsOf(UUID claimId) {
        throw new IllegalStateException("Payments cannot look up the payments");
    }
}
