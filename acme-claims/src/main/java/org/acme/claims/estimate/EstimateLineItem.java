package org.acme.claims.estimate;

import java.math.BigDecimal;

/**
 * One line of a garage estimate.
 *
 * @param description what the line is for
 * @param amount the price of the line
 */
public record EstimateLineItem(String description, BigDecimal amount) {
}
