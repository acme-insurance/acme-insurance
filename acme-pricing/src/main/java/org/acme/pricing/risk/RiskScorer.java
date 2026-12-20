package org.acme.pricing.risk;

/**
 * Agent that rates the risk of a policy.
 */
public interface RiskScorer {

    /**
     * Rates the risk from typed facts.
     *
     * @param auditSubject the subject of the audit entry of the call, the claim id. It never goes into the prompt.
     * @param facts the typed facts
     * @return the risk level and its rationale
     * @throws RiskException if the model times out, fails, answers something unusable, or the call cannot be recorded
     */
    RiskAssessment score(String auditSubject, RiskFacts facts);
}
