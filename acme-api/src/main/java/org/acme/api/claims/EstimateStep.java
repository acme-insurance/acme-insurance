package org.acme.api.claims;

import java.math.BigDecimal;
import java.util.List;

/**
 * The estimate extracted from the garage document. Amounts are in the estimate's currency.
 *
 * @param garageName name of the garage
 * @param vehiclePlate plate of the repaired vehicle
 * @param lineItems the lines of the estimate, empty when none
 * @param total the total stated by the garage
 * @param currency ISO currency code
 * @param consistent whether the stated total matches the sum of the lines
 * @param rationale why this step produced this result
 */
public record EstimateStep(String garageName, String vehiclePlate, List<LineItem> lineItems, BigDecimal total,
        String currency, boolean consistent, String rationale) {

    /**
     * One line of the estimate.
     *
     * @param description what the line is for
     * @param amount the price of the line
     */
    public record LineItem(String description, BigDecimal amount) {
    }

    /**
     * Makes the line items immutable and never null.
     */
    public EstimateStep {
        lineItems = lineItems == null ? List.of() : List.copyOf(lineItems);
    }
}
