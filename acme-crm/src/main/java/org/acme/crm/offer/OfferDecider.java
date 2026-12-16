package org.acme.crm.offer;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;

/**
 * Lists proposed offers and stores the decision of a sales rep with an audit entry, in one transaction.
 */
@ApplicationScoped
public class OfferDecider {

    /**
     * Lists the oldest offers with a status, at most one page.
     *
     * @param status the status
     * @return the offers, empty if there is none
     */
    public List<OfferResponse> list(HailOfferStatus status) {
        throw new UnsupportedOperationException();
    }

    /**
     * Decides a proposed offer.
     *
     * @param id the offer id
     * @param request the decision
     * @return the decided offer
     * @throws jakarta.ws.rs.NotFoundException when there is no such offer
     * @throws jakarta.ws.rs.ClientErrorException with status 409 when the offer is already decided
     */
    public OfferResponse decide(long id, OfferDecisionRequest request) {
        throw new UnsupportedOperationException();
    }
}
