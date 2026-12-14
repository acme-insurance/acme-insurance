package org.acme.claims.payments;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Test double for Payments: the payment fails and so does the lookup of the payments of a claim, as when the database
 * is down. It keeps what a real service would have committed and the claims it was asked to pay, so a test can check
 * both. The failed payment is rolled back, as a transaction would, so nothing is committed.
 */
@Alternative
@ApplicationScoped
public class LookupFailingPaymentService implements PaymentService {

    private final List<Payment> committed = new CopyOnWriteArrayList<>();
    private final List<UUID> attempts = new CopyOnWriteArrayList<>();

    /**
     * Returns the payments this double committed.
     *
     * @return the committed payments, empty when none
     */
    public List<Payment> committed() {
        return List.copyOf(committed);
    }

    /**
     * Counts the payment requests received for a claim.
     *
     * @param claimId the claim id
     * @return the number of calls to {@code pay} for the claim
     */
    public long attemptsFor(UUID claimId) {
        return attempts.stream().filter(claimId::equals).count();
    }

    @Override
    public boolean pay(String outboxId, UUID claimId, String policyNumber, BigDecimal amount, String currency) {
        attempts.add(claimId);
        throw new IllegalStateException("Payments cannot process the payment");
    }

    @Override
    public List<Payment> paymentsOf(UUID claimId) {
        throw new IllegalStateException("Payments cannot look up the payments");
    }
}
