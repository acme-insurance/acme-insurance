package org.acme.claims.payments;

import org.acme.api.claims.PaymentStatus;
import org.acme.api.claims.RejectionReason;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A payment recorded by Payments.
 *
 * @param claimId the claim that was paid
 * @param amount  the amount paid
 * @param currency the ISO 4217 currency code of the amount
 * @param recordedAt when the bank answered
 * @param status  the bank's answer
 * @param rejectionReason why the bank rejected the payment, null when it is paid
 * @param attempts how many times the payment was tried, 1 when it is recorded
 */
public record Payment(UUID claimId, BigDecimal amount, String currency, Instant recordedAt,
        PaymentStatus status, RejectionReason rejectionReason, int attempts) {
}
