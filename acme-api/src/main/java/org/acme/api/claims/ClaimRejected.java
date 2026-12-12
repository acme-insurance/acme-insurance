package org.acme.api.claims;

import java.time.Instant;
import java.util.UUID;

/**
 * Event emitted when an adjuster rejects a claim. Other applications use it to follow up with the customer. It
 * carries neither the adjuster's name nor the rationale, because the rationale is free text and can hold personal
 * data.
 *
 * @param claimId the claim id
 * @param policyNumber the policy number of the claim
 * @param customerId the policyholder's customer id
 * @param rejectedAt when the claim was rejected
 */
public record ClaimRejected(UUID claimId, String policyNumber, String customerId, Instant rejectedAt) {
}
