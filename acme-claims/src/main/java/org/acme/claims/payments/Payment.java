package org.acme.claims.payments;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A payment recorded by Payments.
 *
 * @param claimId the claim that was paid
 * @param amount  the amount paid
 * @param currency the ISO 4217 currency code of the amount
 * @param paidAt  when the payment was recorded
 * @param status  the bank's answer
 * @param rejectionReason why the bank rejected the payment, null when it is paid
 * @param attempts how many times the payment was tried, 1 when it is recorded
 */
public record Payment(UUID claimId, BigDecimal amount, String currency, Instant paidAt,
        PaymentStatus status, RejectionReason rejectionReason, int attempts) {

    /**
     * Placeholder until the field is renamed.
     *
     * @return when the bank answered
     */
    public Instant recordedAt() {
        throw new UnsupportedOperationException("recordedAt");
    }
}
