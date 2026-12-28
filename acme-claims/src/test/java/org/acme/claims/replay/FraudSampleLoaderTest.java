package org.acme.claims.replay;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import io.quarkiverse.langchain4j.testing.evaluation.EvaluationSample;
import org.acme.api.claims.FraudLevel;
import org.acme.claims.fraud.FraudAssessment;
import org.acme.claims.fraud.FraudCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class FraudSampleLoaderTest {

    static final UUID FIRST = UUID.fromString("11111111-1111-1111-1111-111111111111");
    static final UUID SECOND = UUID.fromString("22222222-2222-2222-2222-222222222222");
    static final UUID BROKEN = UUID.fromString("33333333-3333-3333-3333-333333333333");

    static String entry(UUID claim, String level) {
        return """
                {"id":1,"subject":"%s","actor":"FraudAgent","recordedAt":"2026-06-15T10:00:00Z","details":{
                 "model":"gpt","promptVersion":"abc","durationMs":12,
                 "input":{"incidentType":"HAIL","incidentDate":"2026-06-14","claimedAmount":5100.00,
                          "daysSinceLastCoverChange":21,"damageConsistentWithDescription":true,
                          "estimateConsistent":true,"previousClaimsCount":0,"suspiciousClaimsAtGarageCount":0,
                          "descriptionSteersModel":false,"estimateSteersModel":false},
                 "output":{"level":"%s","signals":["cover added 21 days before"],"rationale":"Recent cover change."}}}
                """.formatted(claim, level);
    }

    static String unreadableEntry(UUID claim) {
        return """
                {"id":3,"subject":"%s","actor":"FraudAgent","recordedAt":"2026-06-15T10:00:00Z","details":{
                 "model":"gpt","promptVersion":"abc","input":{"incidentType":"NOT_AN_INCIDENT"},
                 "output":"The fraud step could not be completed."}}
                """.formatted(claim);
    }

    @Test
    void ac1ReadsTwoEntriesAndCountsTheUnreadableOne(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("export.json");
        Files.writeString(file, "[" + entry(FIRST, "MEDIUM") + "," + unreadableEntry(BROKEN) + ","
                + entry(SECOND, "LOW") + "]");

        FraudSampleLoader.Export export = new FraudSampleLoader().read(file);

        assertThat(export.skipped()).isEqualTo(1);
        assertThat(export.samples()).extracting(EvaluationSample::name)
                .containsExactly(FIRST.toString(), SECOND.toString());
        EvaluationSample<FraudAssessment> first = export.samples().get(0);
        assertThat(first.parameters().<FraudCase>get(0).previousClaimsCount()).isZero();
        assertThat(first.parameters().<FraudCase>get(0).daysSinceLastCoverChange()).isEqualTo(21);
        assertThat(first.expectedOutput().level()).isEqualTo(FraudLevel.MEDIUM);
        assertThat(first.parameters().<UUID>get(1)).isEqualTo(FIRST);
    }

    @Test
    void loadsThroughTheSampleLoaderInterface(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("export.json");
        Files.writeString(file, "[" + entry(FIRST, "HIGH") + "]");
        FraudSampleLoader loader = new FraudSampleLoader();

        assertThat(loader.supports(file.toString())).isTrue();
        assertThat(loader.load(file.toString(), FraudAssessment.class)).hasSize(1);
    }

    @Test
    void ac1CountsAnEntryWhoseOutputIsATextAsSkipped(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("export.json");
        Files.writeString(file, "[" + entry(FIRST, "LOW") + "," + unreadableEntry(BROKEN) + "]");

        FraudSampleLoader.Export export = new FraudSampleLoader().read(file);

        assertThat(export.samples()).hasSize(1);
        assertThat(export.skipped()).isEqualTo(1);
    }

    @Test
    void ac2CountsAnEntryWithoutSubjectAsSkipped(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("export.json");
        Files.writeString(file, "[" + entry(FIRST, "LOW").replace("\"subject\":\"" + FIRST + "\",", "") + "]");

        FraudSampleLoader.Export export = new FraudSampleLoader().read(file);

        assertThat(export.samples()).isEmpty();
        assertThat(export.skipped()).isEqualTo(1);
    }

    @Test
    void ac1ReadsAnEntryWithoutEstimateSteersModelAsFalse(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("export.json");
        Files.writeString(file, "[" + entry(FIRST, "LOW").replace(",\"estimateSteersModel\":false", "") + "]");

        FraudSampleLoader.Export export = new FraudSampleLoader().read(file);

        assertThat(export.skipped()).isZero();
        assertThat(export.samples()).hasSize(1);
        assertThat(export.samples().get(0).parameters().<FraudCase>get(0).estimateSteersModel()).isFalse();
    }

    @Test
    void ac2KeepsEstimateSteersModelTrue(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("export.json");
        Files.writeString(file, "[" + entry(FIRST, "LOW").replace("\"estimateSteersModel\":false", "\"estimateSteersModel\":true") + "]");

        FraudSampleLoader.Export export = new FraudSampleLoader().read(file);

        assertThat(export.skipped()).isZero();
        assertThat(export.samples().get(0).parameters().<FraudCase>get(0).estimateSteersModel()).isTrue();
    }

    @Test
    void ac5ReadsAnEntryRecordedBeforeTheSharedCallAndOneRecordedAfterIt(@TempDir Path dir) throws IOException {
        String after = entry(SECOND, "LOW").replace("\"model\":\"gpt\",",
                "\"model\":\"gpt\",\"servedModel\":\"gpt-2026\",\"traceId\":null,");
        Path file = dir.resolve("export.json");
        Files.writeString(file, "[" + entry(FIRST, "MEDIUM") + "," + after + "]");

        FraudSampleLoader.Export export = new FraudSampleLoader().read(file);

        assertThat(export.samples()).hasSize(2);
        assertThat(export.skipped()).isZero();
    }
}
