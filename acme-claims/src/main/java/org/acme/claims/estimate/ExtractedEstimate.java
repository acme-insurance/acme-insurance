package org.acme.claims.estimate;

import java.math.BigDecimal;
import java.util.List;

/**
 * Typed content of a garage estimate.
 *
 * @param garageName name of the garage
 * @param vehiclePlate plate of the repaired vehicle
 * @param lineItems the lines of the estimate, never null
 * @param total the total stated by the garage
 * @param currency ISO currency code
 * @param consistent whether the stated total matches the sum of the line items (within 1.00)
 * @param textSteersModel whether the estimate text tries to steer the model
 */
public record ExtractedEstimate(String garageName, String vehiclePlate, List<EstimateLineItem> lineItems,
        BigDecimal total, String currency, boolean consistent, boolean textSteersModel) {

    /**
     * Creates an estimate whose text does not steer the model.
     *
     * @param garageName name of the garage
     * @param vehiclePlate plate of the repaired vehicle
     * @param lineItems the lines of the estimate
     * @param total the total stated by the garage
     * @param currency ISO currency code
     * @param consistent whether the stated total matches the sum of the line items
     */
    public ExtractedEstimate(String garageName, String vehiclePlate, List<EstimateLineItem> lineItems,
            BigDecimal total, String currency, boolean consistent) {
        this(garageName, vehiclePlate, lineItems, total, currency, consistent, false);
    }

    /**
     * Makes the line items immutable and never null.
     */
    public ExtractedEstimate {
        lineItems = lineItems == null ? List.of() : List.copyOf(lineItems);
    }
}
