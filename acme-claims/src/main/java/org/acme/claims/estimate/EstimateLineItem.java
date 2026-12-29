package org.acme.claims.estimate;

import java.math.BigDecimal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * One line of a garage estimate.
 *
 * @param description what the line is for
 * @param amount the price of the line
 */
public record EstimateLineItem(@NotBlank String description, @NotNull BigDecimal amount) {
}
