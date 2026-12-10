package org.acme.api.claims;

/**
 * Lifecycle status of a claim.
 */
public enum ClaimStatus {
    REGISTERED,
    ASSESSING,
    AWAITING_ADJUSTER,
    READY_FOR_AUTO_DECISION,
    ASSESSMENT_FAILED,
    APPROVED,
    REJECTED
}
