package org.acme.api.claims;

import java.math.BigDecimal;

/**
 * The coverage decision. Amounts are in euros.
 *
 * @param covered whether the policy covers the claim
 * @param payableAmount the amount Acme would pay, zero when not covered
 * @param deductible the deductible applied
 * @param rationale why the claim is or is not covered
 */
public record CoverageStep(boolean covered, BigDecimal payableAmount, BigDecimal deductible, String rationale) {
}
