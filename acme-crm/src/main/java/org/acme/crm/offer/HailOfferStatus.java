package org.acme.crm.offer;

/**
 * Where a hail protection offer stands.
 */
public enum HailOfferStatus {
    /**
     * Written and stored, waiting for a sales rep.
     */
    PROPOSED,
    /**
     * Approved by a sales rep.
     */
    APPROVED,
    /**
     * Rejected by a sales rep.
     */
    REJECTED,
    /**
     * The offer agent was shed: the offer has no text yet and is written again later. It is not listed.
     */
    DEFERRED
}
