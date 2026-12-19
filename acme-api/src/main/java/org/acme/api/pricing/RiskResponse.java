package org.acme.api.pricing;

import java.time.Instant;

/**
 * The latest risk reassessment of a policy.
 *
 * @param policyNumber the policy
 * @param level the risk level
 * @param rationale why the level was chosen
 * @param assessedAt when the risk was assessed
 */
public record RiskResponse(String policyNumber, RiskLevel level, String rationale, Instant assessedAt) {
}
