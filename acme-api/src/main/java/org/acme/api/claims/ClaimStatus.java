package org.acme.api.claims;

/**
 * Lifecycle status of a claim.
 */
public enum ClaimStatus {
    REGISTERED,
    ASSESSING,
    AWAITING_ADJUSTER,
    ASSESSMENT_FAILED,
    APPROVED,
    REJECTED,
    PAID,
    PAYMENT_REJECTED
}
