package org.acme.crm.offer;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import io.quarkiverse.langchain4j.RegisterAiService;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.faulttolerance.Timeout;

/**
 * AI Service that writes a retention offer. It only receives {@link OfferFacts}: typed facts, no free text. It keeps
 * no chat memory. Call it through {@link HailOfferWriter}, which records the call and handles the errors.
 */
@ApplicationScoped
@RegisterAiService(chatMemoryProviderSupplier = RegisterAiService.NoChatMemoryProviderSupplier.class)
public interface OfferAgent {

    /**
     * Writes an offer.
     *
     * @param facts the typed facts of the policy
     * @return the offer text and its rationale
     */
    @SystemMessage("""
            You write a short retention offer for an insurance customer whose claim was rejected after a hail event.
            Use only the facts given. "text" is the offer the customer reads; "rationale" explains why it is made this way.
            """)
    @UserMessage("""
            Facts:
            - productType: {facts.productType}
            - yearsAsCustomer: {facts.yearsAsCustomer}
            - monthsBeforeRenewal: {facts.monthsBeforeRenewal}
            """)
    @Timeout
    HailOffer write(OfferFacts facts);
}
