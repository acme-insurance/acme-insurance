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

    public CoverageResult {
        Objects.requireNonNull(payableAmount, "payableAmount");
        Objects.requireNonNull(deductible, "deductible");
        Objects.requireNonNull(rationale, "rationale");
    }
}
