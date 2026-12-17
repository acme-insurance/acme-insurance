package org.acme.claims;

import org.acme.api.claims.ClaimStatus;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Assertion helper for tests that read an approved claim back.
 */
public final class ApprovedClaimStatus {

    private ApprovedClaimStatus() {
    }

    /**
     * Checks that the status of an approved claim is {@code APPROVED} or {@code PAID}. The payment workflow moves
     * the claim to {@code PAID} in the background, so both are valid when a test reads it after the decision.
     */
    public static void assertApprovedOrPaid(ClaimStatus status) {
        assertThat(status).isIn(ClaimStatus.APPROVED, ClaimStatus.PAID);
    }
}
