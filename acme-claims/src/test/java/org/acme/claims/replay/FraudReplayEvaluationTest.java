package org.acme.claims.replay;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;

import io.quarkiverse.langchain4j.testing.evaluation.EvaluationReport;
import io.quarkiverse.langchain4j.testing.evaluation.Scorer;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.claims.damage.SteeringEvaluationProfile;
import org.acme.claims.fraud.FraudAssessment;
import org.acme.claims.fraud.FraudScorer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Replays the recorded calls of the {@code FraudAgent} against today's prompt and the real model. It does not run in a
 * normal build: run it with the Maven profile {@code evaluation}, {@code OPENAI_API_KEY} set and the export file in
 * {@code -Dacme.replay.export=<path>}. The report goes to {@code target/fraud-replay-report.md}.
 */
@QuarkusTest
@TestProfile(SteeringEvaluationProfile.class)
@Tag("evaluation")
class FraudReplayEvaluationTest {

    @Inject
    FraudScorer fraudScorer;

    @Test
    void replaysTheRecordedFraudCalls() throws IOException {
        String export = System.getProperty("acme.replay.export");
        assertThat(export).as("system property acme.replay.export").isNotBlank();
        FraudSampleLoader.Export loaded = new FraudSampleLoader().read(Path.of(export));

        EvaluationReport<FraudAssessment> report;
        try (Scorer scorer = new Scorer(1)) {
            report = scorer.evaluate(loaded.samples(), new FraudReplay(fraudScorer).function(),
                    new FraudLevelStrategy());
        }
        report.writeReport(new File("target/fraud-replay-report.md"));

        System.out.printf("Fraud replay: %d samples, %d skipped, score %.2f%n", loaded.samples().size(),
                loaded.skipped(), report.score());
    }
}
