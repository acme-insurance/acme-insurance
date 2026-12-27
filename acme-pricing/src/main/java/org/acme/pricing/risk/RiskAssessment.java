package org.acme.pricing.risk;

import org.acme.api.pricing.RiskLevel;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * The answer of the risk agent.
 *
 * @param level the risk level
 * @param rationale why the level was chosen, stored with the decision
 */
public record RiskAssessment(@NotNull RiskLevel level, @NotBlank String rationale) {
}
