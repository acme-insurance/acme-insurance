package org.acme.claims.fraud;

import java.util.UUID;

/**
 * Agent that scores how suspicious a claim looks.
 */
public interface FraudScorer {

    /**
     * Scores a claim from derived facts only.
     *
     * @param claimId the claim, the subject of the audit entry of the call
     * @param fraudCase the derived facts of the claim
     * @return the level, the signals and the rationale
     * @throws FraudScoringException if the model times out, fails, answers something unusable, or the call cannot be recorded
     */
    FraudAssessment score(UUID claimId, FraudCase fraudCase);
}
