package org.acme.pricing.risk;

import org.acme.api.pricing.RiskLevel;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * The answer of the risk agent.
 *
 * @param level the risk level
 * @param rationale why the level was chosen, stored with the decision, at most 2000 characters, the size of the column
 */
public record RiskAssessment(@NotNull RiskLevel level, @NotBlank @Size(max = 2000) String rationale) {
}
