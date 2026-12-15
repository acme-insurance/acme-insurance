package org.acme.crm.offer;

import jakarta.enterprise.context.ApplicationScoped;

/**
 * {@link HailOfferWriter} backed by the {@link OfferAgent} AI Service.
 */
@ApplicationScoped
public class LlmHailOfferWriter implements HailOfferWriter {

    @Override
    public HailOffer write(OfferFacts facts, String auditSubject) {
        throw new UnsupportedOperationException();
    }
}
