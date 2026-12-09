package org.acme.claims.estimate;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import io.quarkiverse.langchain4j.RegisterAiService;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * AI Service that reads the data of a garage estimate. Call it through {@link EstimateExtractor}, which adds the
 * timeout, the validation and the error handling.
 */
@ApplicationScoped
@RegisterAiService(chatMemoryProviderSupplier = RegisterAiService.NoChatMemoryProviderSupplier.class)
public interface EstimateAgent {

    /**
     * Extracts the data of a garage estimate.
     *
     * @param estimateText the text of the estimate
     * @return the garage, the plate, the currency, the total and the line items
     */
    @SystemMessage("""
            Extract the data of the garage estimate you are given.
            "currency" is an ISO code; "total" and each line "amount" are numbers.
            """)
    @UserMessage("""
            Estimate:
            {estimateText}
            """)
    EstimateAnswer extract(String estimateText);
}
