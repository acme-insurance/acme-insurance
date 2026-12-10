package org.acme.claims.customerview;

import org.acme.api.claims.RetentionRisk;
import org.acme.api.claims.ValueTier;

/**
 * The model's answer about a customer.
 *
 * @param valueTier     how much the customer is worth
 * @param retentionRisk how likely the customer is to leave
 * @param summary       short explanation
 */
public record CustomerAssessment(ValueTier valueTier, RetentionRisk retentionRisk, String summary) {
}
