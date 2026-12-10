package org.acme.claims.estimate;

import java.math.BigDecimal;
import java.util.List;

import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * Raw answer of the {@link EstimateAgent}. Any field can be missing: {@link LlmEstimateExtractor} checks it.
 *
 * @param garageName name of the garage
 * @param vehiclePlate plate of the repaired vehicle
 * @param currency ISO currency code
 * @param total the total stated by the garage
 * @param lineItems the lines of the estimate
 */
public record EstimateAnswer(
        @JsonDeserialize(using = StrictStringDeserializer.class) String garageName,
        @JsonDeserialize(using = StrictStringDeserializer.class) String vehiclePlate,
        @JsonDeserialize(using = StrictStringDeserializer.class) String currency, BigDecimal total,
        List<EstimateLineItem> lineItems) {
}
