package org.acme.crm.offer;

/**
 * What a sales rep decides about a proposed offer.
 */
public enum OfferDecisionOutcome {
    /**
     * The offer is approved.
     */
    APPROVED,
    /**
     * The offer is rejected.
     */
    REJECTED;

    /**
     * Gives the status an offer has once this outcome is decided.
     *
     * @return the status
     */
    public HailOfferStatus toStatus() {
        return HailOfferStatus.valueOf(name());
    }
}
