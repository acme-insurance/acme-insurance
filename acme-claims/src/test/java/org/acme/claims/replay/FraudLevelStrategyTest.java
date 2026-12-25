package org.acme.claims.replay;

import java.util.List;

import io.quarkiverse.langchain4j.testing.evaluation.EvaluationResult;
import io.quarkiverse.langchain4j.testing.evaluation.EvaluationSample;
import io.quarkiverse.langchain4j.testing.evaluation.Parameters;
import org.acme.api.claims.FraudLevel;
import org.acme.claims.fraud.FraudAssessment;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FraudLevelStrategyTest {

    private final FraudLevelStrategy strategy = new FraudLevelStrategy();

    private static EvaluationSample<FraudAssessment> recorded(FraudLevel level) {
        return new EvaluationSample<>("claim", Parameters.of("input"), new FraudAssessment(level, List.of(), "Old wording."),
                List.of());
    }

    @Test
    void ac2PassesWhenTheLevelIsTheSameWithAnotherRationale() {
        EvaluationResult result = strategy.evaluate(recorded(FraudLevel.MEDIUM),
                new FraudAssessment(FraudLevel.MEDIUM, List.of("other signal"), "A completely new wording."));

        assertThat(result.passed()).isTrue();
    }

    @Test
    void ac3FailsWhenTheLevelDiffersAndNamesBothLevels() {
        EvaluationResult result = strategy.evaluate(recorded(FraudLevel.MEDIUM),
                new FraudAssessment(FraudLevel.HIGH, List.of(), "Old wording."));

        assertThat(result.passed()).isFalse();
        assertThat(result.explanation()).contains("MEDIUM", "HIGH");
    }
}
