package org.acme.api.pricing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * One loss that Pricing recorded for an approved claim.
 *
 * @param claimId the claim id
 * @param amount the approved amount
 * @param currency the ISO 4217 currency code of the amount
 * @param approvedAt when the claim was approved
 */
public record LossResponse(UUID claimId, BigDecimal amount, String currency, Instant approvedAt) {
}
