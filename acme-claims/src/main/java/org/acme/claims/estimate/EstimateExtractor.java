package org.acme.claims.estimate;

import java.util.UUID;

/**
 * Agent that reads the text of a garage estimate and returns typed data.
 */
public interface EstimateExtractor {

    /**
     * Extracts the typed content of an estimate.
     *
     * @param claimId the id of the claim, the subject of the audit entry
     * @param estimateText the estimate as text
     * @return the extracted estimate
     * @throws EstimateExtractionException if the model times out or its answer cannot be mapped
     */
    ExtractedEstimate extract(UUID claimId, String estimateText);
}
