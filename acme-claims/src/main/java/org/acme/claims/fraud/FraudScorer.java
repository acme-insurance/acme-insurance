package org.acme.claims.fraud;

/**
 * Agent that scores how suspicious a claim looks.
 */
public interface FraudScorer {

    /**
     * Scores a claim from derived facts only.
     *
     * @param fraudCase the derived facts of the claim
     * @return the level, the signals and the rationale
     * @throws FraudScoringException if the model times out, fails, or answers something unusable
     */
    FraudAssessment score(FraudCase fraudCase);
}
