package org.acme.api.claims;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * The adjuster's decision on a claim. The amount is always in euros.
 *
 * @param outcome the outcome
 * @param amount the amount in euros, more than 0, it may differ from the proposal's payable amount. Required for
 *        {@code APPROVED}, forbidden for {@code REJECTED}
 * @param adjuster who decides
 * @param rationale why, kept so the decision can be explained
 */
@ValidDecision
public record DecisionRequest(
        @NotNull ClaimOutcome outcome,
        @Positive @Digits(integer = 10, fraction = 2) BigDecimal amount,
        @NotBlank @Size(max = 200) String adjuster,
        @NotBlank @Size(max = 2000) String rationale) {
}
