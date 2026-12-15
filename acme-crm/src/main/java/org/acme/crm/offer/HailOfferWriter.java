package org.acme.crm.offer;

/**
 * Agent that writes an offer after a hail claim.
 */
public interface HailOfferWriter {

    /**
     * Writes an offer from typed facts.
     *
     * @param facts the typed facts of the policy
     * @param auditSubject the subject of the audit entry of the call, for example the customer or claim id. It never
     *        goes into the prompt.
     * @return the offer text and its rationale
     * @throws HailOfferException if the model times out, fails, or the call cannot be recorded
     */
    HailOffer write(OfferFacts facts, String auditSubject);
}
