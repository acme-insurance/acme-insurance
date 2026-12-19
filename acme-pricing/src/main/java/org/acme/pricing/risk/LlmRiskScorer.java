package org.acme.pricing.risk;

import jakarta.enterprise.context.ApplicationScoped;

/**
 * {@link RiskScorer} backed by the {@link RiskAgent} AI Service.
 */
@ApplicationScoped
public class LlmRiskScorer implements RiskScorer {

    @Override
    public RiskAssessment score(String auditSubject, RiskFacts facts) {
        throw new UnsupportedOperationException();
    }
}
