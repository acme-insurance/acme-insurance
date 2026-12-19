package org.acme.pricing.risk;

import org.acme.api.pricing.RiskLevel;

/**
 * The answer of the risk agent.
 *
 * @param level the risk level
 * @param rationale why the level was chosen, stored with the decision
 */
public record RiskAssessment(RiskLevel level, String rationale) {
}
