package org.acme.claims.replay;

import io.quarkiverse.langchain4j.testing.evaluation.EvaluationResult;
import io.quarkiverse.langchain4j.testing.evaluation.EvaluationSample;
import io.quarkiverse.langchain4j.testing.evaluation.EvaluationStrategy;
import org.acme.claims.fraud.FraudAssessment;

/**
 * Passes when the new fraud level is the recorded one. The wording of the rationale does not count.
 */
public class FraudLevelStrategy implements EvaluationStrategy<FraudAssessment> {

    @Override
    public EvaluationResult evaluate(EvaluationSample<FraudAssessment> sample, FraudAssessment actual) {
        if (sample.expectedOutput().level() == actual.level()) {
            return EvaluationResult.passed(1.0);
        }
        return EvaluationResult.failed("Fraud level changed from " + sample.expectedOutput().level() + " to "
                + actual.level());
    }
}
