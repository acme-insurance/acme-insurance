package org.acme.claims.estimate;

import java.math.BigDecimal;
import java.util.List;

/**
 * Raw answer of the {@link EstimateAgent}. Any field can be missing: {@link LlmEstimateExtractor} checks it.
 *
 * @param garageName name of the garage
 * @param vehiclePlate plate of the repaired vehicle
 * @param currency ISO currency code
 * @param total the total stated by the garage
 * @param lineItems the lines of the estimate
 */
public record EstimateAnswer(String garageName, String vehiclePlate, String currency, BigDecimal total,
        List<EstimateLineItem> lineItems) {
}
