package org.acme.claims.replay;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import io.quarkiverse.langchain4j.testing.evaluation.EvaluationReport;
import io.quarkiverse.langchain4j.testing.evaluation.Scorer;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.claims.fraud.FraudAssessment;
import org.acme.claims.fraud.FraudScorer;
import org.acme.claims.llm.StubChatModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class FraudReplayScorerTest {

    @Inject
    FraudScorer fraudScorer;

    @Inject
    StubChatModel model;

    @BeforeEach
    void resetModel() {
        model.reset();
    }

    private static String answer(String level) {
        return """
                {"level":"%s","signals":[],"rationale":"New wording."}
                """.formatted(level);
    }

    @Test
    void ac4ReportsOnePassedAndOneFailedSample(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("export.json");
        Files.writeString(file, "[" + FraudSampleLoaderTest.entry(FraudSampleLoaderTest.FIRST, "MEDIUM") + ","
                + FraudSampleLoaderTest.entry(FraudSampleLoaderTest.SECOND, "LOW") + "]");
        FraudSampleLoader.Export export = new FraudSampleLoader().read(file);
        // The stub answers MEDIUM to the first request and HIGH to the second one: the replay runs one sample at a time.
        java.util.concurrent.atomic.AtomicInteger turn = new java.util.concurrent.atomic.AtomicInteger();
        model.answerWith(() -> answer(turn.getAndIncrement() == 0 ? "MEDIUM" : "HIGH"));

        EvaluationReport<FraudAssessment> report;
        try (Scorer scorer = new Scorer(1)) {
            report = scorer.evaluate(export.samples(), new FraudReplay(fraudScorer).function(),
                    new FraudLevelStrategy());
        }

        assertThat(report.evaluations()).hasSize(2);
        assertThat(report.evaluations()).filteredOn(e -> e.passed()).hasSize(1);
        assertThat(report.evaluations()).filteredOn(e -> !e.passed()).hasSize(1)
                .allSatisfy(e -> assertThat(e.sample().name()).isEqualTo(FraudSampleLoaderTest.SECOND.toString()));
    }
}
