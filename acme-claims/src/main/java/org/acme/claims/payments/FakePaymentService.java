package org.acme.claims.payments;

import org.acme.api.claims.PaymentStatus;
import org.acme.api.claims.RejectionReason;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * In-process fake of the Payments application: it records the bank's answer to each payment: paid, or rejected for the policies listed in the configuration. It ignores a message whose
 * {@code outbox-id} it has seen, and a second request for a claim that is already paid (ADR 0005).
 * A claim whose payment was rejected is paid again on its next request.
 */
@ApplicationScoped
public class FakePaymentService implements PaymentService {

    private final Clock clock;

    private final PaymentsFakeConfig config;

    public FakePaymentService(Clock clock, PaymentsFakeConfig config) {
        this.clock = clock;
        this.config = config;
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
        List<PaymentEntity> existing = PaymentEntity.listByClaimId(claimId);
        if (!existing.isEmpty()) {
            PaymentEntity rejected = existing.getFirst();
            if (rejected.status != PaymentStatus.REJECTED) {
                return false;
            }
            // The bank rejects only the first attempt: it does not check the IBAN, and accepts any later attempt.
            rejected.status = PaymentStatus.PAID;
            rejected.rejectionReason = null;
            rejected.recordedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
            rejected.attempts++;
            return true;
        }
        PaymentEntity payment = new PaymentEntity();
        payment.claimId = claimId;
        payment.amount = amount;
        payment.currency = currency;
        // PostgreSQL keeps microseconds.
        payment.recordedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
        payment.attempts = 1;
        if (config.invalidIbanPolicies().orElse(List.of()).contains(policyNumber)) {
            payment.status = PaymentStatus.REJECTED;
            payment.rejectionReason = RejectionReason.INVALID_IBAN;
        } else {
            payment.status = PaymentStatus.PAID;
        }
        payment.persist();
        return true;
    }

    @Override
    @Transactional
    public List<Payment> paymentsOf(UUID claimId) {
        return PaymentEntity.listByClaimId(claimId).stream()
                .map(row -> new Payment(row.claimId, row.amount, row.currency, row.recordedAt, row.status, row.rejectionReason, row.attempts)).toList();
    }
}
