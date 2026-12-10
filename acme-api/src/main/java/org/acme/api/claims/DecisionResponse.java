package org.acme.api.claims;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The stored decision of a claim. It belongs to the proposal of the claim: there is one proposal per claim.
 *
 * @param outcome the outcome
 * @param amount the amount in euros, {@code null} for a rejection
 * @param adjuster who decided
 * @param rationale why
 * @param decidedAt when the decision was stored
 */
public record DecisionResponse(ClaimOutcome outcome, BigDecimal amount, String adjuster, String rationale,
        Instant decidedAt) {
}
