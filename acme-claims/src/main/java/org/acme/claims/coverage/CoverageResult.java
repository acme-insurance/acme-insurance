package org.acme.claims.coverage;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * The outcome of a coverage check. Amounts are in euros.
 *
 * @param covered       whether the policy covers the claim
 * @param payableAmount the amount Acme would pay, zero when not covered
 * @param deductible    the deductible applied, zero when the claim is not covered
 * @param rationale     why the claim is or is not covered, stored with the decision
 */
public record CoverageResult(boolean covered, BigDecimal payableAmount, BigDecimal deductible, String rationale) {

    /**
     * Validates the components.
     *
     * @throws NullPointerException     if the amounts or the rationale are null
     * @throws IllegalArgumentException if the payable amount is below zero
     */
    public CoverageResult {
        Objects.requireNonNull(payableAmount, "payableAmount");
        if (payableAmount.signum() < 0) {
            throw new IllegalArgumentException("payableAmount must not be negative: " + payableAmount);
        }
        Objects.requireNonNull(deductible, "deductible");
        Objects.requireNonNull(rationale, "rationale");
    }
}
