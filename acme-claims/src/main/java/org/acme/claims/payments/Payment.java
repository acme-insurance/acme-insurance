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
 */
public record Payment(UUID claimId, BigDecimal amount, String currency, Instant paidAt) {
}
