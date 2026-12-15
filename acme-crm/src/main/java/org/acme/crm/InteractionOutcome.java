package org.acme.crm;

import org.acme.api.claims.ClaimOutcome;

/**
 * Outcome of a claim decision, as recorded in a customer interaction.
 */
public enum InteractionOutcome {
    APPROVED,
    REJECTED;

    /**
     * Maps this outcome to the outcome exposed by the API.
     *
     * @return the matching claim outcome
     */
    public ClaimOutcome toClaimOutcome() {
        return switch (this) {
            case APPROVED -> ClaimOutcome.APPROVED;
            case REJECTED -> ClaimOutcome.REJECTED;
        };
    }
}
