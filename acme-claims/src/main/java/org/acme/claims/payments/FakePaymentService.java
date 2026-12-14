package org.acme.claims.payments;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * In-process fake of the Payments application: it records payments and always succeeds. It ignores a message whose
 * {@code outbox-id} it has seen, and a second request for a claim that is already paid (ADR 0005).
 */
@ApplicationScoped
public class FakePaymentService implements PaymentService {

    private final Clock clock;

    public FakePaymentService(Clock clock) {
        this.clock = clock;
    }

    @Override
    @Transactional
    public boolean pay(String outboxId, UUID claimId, String policyNumber, BigDecimal amount, String currency) {
        if (ProcessedMessageEntity.existsByOutboxId(outboxId)) {
            return false;
        }
        ProcessedMessageEntity processed = new ProcessedMessageEntity();
        processed.outboxId = outboxId;
        processed.persist();
        if (!PaymentEntity.listByClaimId(claimId).isEmpty()) {
            return false;
        }
        PaymentEntity payment = new PaymentEntity();
        payment.claimId = claimId;
        payment.amount = amount;
        payment.currency = currency;
        // PostgreSQL keeps microseconds.
        payment.paidAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
        payment.persist();
        return true;
    }

    @Override
    @Transactional
    public List<Payment> paymentsOf(UUID claimId) {
        return PaymentEntity.listByClaimId(claimId).stream()
                .map(row -> new Payment(row.claimId, row.amount, row.currency, row.paidAt, null, null, 0)).toList();
    }
}
