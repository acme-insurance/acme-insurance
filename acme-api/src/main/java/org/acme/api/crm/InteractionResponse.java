package org.acme.api.crm;

import org.acme.api.claims.ClaimOutcome;

import java.time.Instant;
import java.util.UUID;

/**
 * One interaction recorded in CRM for a decided claim.
 *
 * @param claimId the decided claim
 * @param outcome the decision
 * @param decidedAt when the claim was decided
 */
public record InteractionResponse(UUID claimId, ClaimOutcome outcome, Instant decidedAt) {
}
