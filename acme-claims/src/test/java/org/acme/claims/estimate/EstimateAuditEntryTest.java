package org.acme.claims.estimate;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.acme.audit.AuditEntry;
import org.acme.audit.RecordingAuditLog;
import org.acme.claims.AssessmentSteps;
import org.acme.claims.llm.TestLlmConfig;
import org.acme.promptversion.HashedPromptVersions;
import org.acme.promptversion.PromptVersions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EstimateAuditEntryTest {

    private static final String ESTIMATE = "CARROSSERIE MARTIN - Lyon\nTOTAL: 100.00 EUR";

    private static final EstimateAnswer ANSWER = new EstimateAnswer("Carrosserie Martin", "AB-123-CD", "EUR",
            new BigDecimal("100.00"), List.of(new EstimateLineItem("Roof", new BigDecimal("100.00"))));

    private final ObjectMapper mapper = new ObjectMapper();
    private final PromptVersions versions = new HashedPromptVersions();
    private final RecordingAuditLog auditLog = new RecordingAuditLog();
    private final UUID claim = UUID.randomUUID();
    private ExecutorService executor;

    @BeforeEach
    void startExecutor() {
        executor = Executors.newCachedThreadPool();
    }

    @AfterEach
    void stopExecutor() {
        executor.shutdownNow();
    }

    private EstimateExtractor extractor(EstimateAgent agent) {
        return new LlmEstimateExtractor(agent, TestLlmConfig.of(Duration.ofSeconds(5)), executor, auditLog, versions,
                mapper);
    }

    private JsonNode onlyDetails() {
        List<AuditEntry> entries = auditLog.entriesOf(claim.toString());
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().actor()).isEqualTo("EstimateAgent");
        assertThat(entries.getFirst().action()).isEqualTo("agent-call");
        return mapper.readTree(entries.getFirst().details());
    }

    @Test
    void aSuccessfulCallRecordsModelPromptVersionInputOutputAndDuration() {
        ExtractedEstimate result = extractor(text -> ANSWER).extract(claim, ESTIMATE);

        JsonNode details = onlyDetails();
        assertThat(details.get("model").asString()).isEqualTo("test-model");
        assertThat(details.get("promptVersion").asString()).isEqualTo(versions.of(EstimateAgent.class));
        assertThat(details.get("input")).isEqualTo(mapper.valueToTree(java.util.Map.of("text", ESTIMATE)));
        assertThat(details.get("output")).isEqualTo(mapper.readTree(mapper.writeValueAsString(AssessmentSteps.toStep(result))));
        assertThat(details.get("durationMs").asLong()).isBetween(0L, 5_000L);
    }

    @Test
    void aFailedCallRecordsTheFixedReasonAndNotTheExceptionMessage() {
        EstimateExtractor extractor = extractor(text -> {
            throw new IllegalStateException("secret-model-message");
        });

        assertThatThrownBy(() -> extractor.extract(claim, ESTIMATE)).isInstanceOf(EstimateExtractionException.class);

        JsonNode details = onlyDetails();
        assertThat(details.get("output")).isEqualTo(mapper.valueToTree(AssessmentSteps.reason("estimate")));
        assertThat(auditLog.entriesOf(claim.toString()).getFirst().details()).doesNotContain("secret-model-message");
    }

    @Test
    void anAnswerThatCannotBeMappedRecordsTheFixedReason() {
        EstimateExtractor extractor = extractor(text -> new EstimateAnswer(null, null, null, null, null));

        assertThatThrownBy(() -> extractor.extract(claim, ESTIMATE)).isInstanceOf(EstimateExtractionException.class);

        assertThat(onlyDetails().get("output")).isEqualTo(mapper.valueToTree(AssessmentSteps.reason("estimate")));
    }

    @Test
    void anAuditWriteFailureFailsTheExtraction() {
        auditLog.failOnWrite();

        assertThatThrownBy(() -> extractor(text -> ANSWER).extract(claim, ESTIMATE))
                .isInstanceOf(EstimateExtractionException.class);
    }
}
