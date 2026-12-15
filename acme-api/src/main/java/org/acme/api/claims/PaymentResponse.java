package org.acme.api.claims;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One payment recorded for a claim.
 *
 * @param amount the amount paid
 * @param currency the ISO 4217 currency code of the amount
 * @param recordedAt when the bank answered
 * @param status the bank's answer: PAID or REJECTED
 * @param rejectionReason why the bank rejected the payment, null when it is paid
 */
public record PaymentResponse(BigDecimal amount, String currency, Instant recordedAt, String status,
        String rejectionReason) {
}
