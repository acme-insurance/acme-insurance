package org.acme.claims.estimate;

/**
 * Agent that reads the text of a garage estimate and returns typed data.
 */
public interface EstimateExtractor {

    /**
     * Extracts the typed content of an estimate.
     *
     * @param estimateText the estimate as text
     * @return the extracted estimate
     * @throws EstimateExtractionException if the model times out or its answer cannot be mapped
     */
    ExtractedEstimate extract(String estimateText);
}
