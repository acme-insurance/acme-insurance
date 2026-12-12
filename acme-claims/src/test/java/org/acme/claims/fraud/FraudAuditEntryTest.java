package org.acme.claims.fraud;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.acme.api.claims.FraudLevel;
import org.acme.api.claims.IncidentType;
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

class FraudAuditEntryTest {

    private static final FraudCase CASE = new FraudCase(IncidentType.HAIL, LocalDate.of(2026, 6, 14),
            new BigDecimal("5100.00"), 21, true, true, 0, 0, false);

    private static final FraudAssessment ANSWER = new FraudAssessment(FraudLevel.MEDIUM,
            List.of("comprehensive cover added 21 days before the incident"), "Recent cover change.");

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

    private FraudScorer scorer(FraudAgent agent) {
        return new LlmFraudScorer(agent, TestLlmConfig.of(Duration.ofSeconds(5)), executor, auditLog, versions,
                mapper);
    }

    private JsonNode onlyDetails() {
        List<AuditEntry> entries = auditLog.entriesOf(claim.toString());
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().actor()).isEqualTo("FraudAgent");
        assertThat(entries.getFirst().action()).isEqualTo("agent-call");
        return mapper.readTree(entries.getFirst().details());
    }

    @Test
    void aSuccessfulCallRecordsModelPromptVersionInputOutputAndDuration() {
        FraudAssessment result = scorer(fraudCase -> ANSWER).score(claim, CASE);

        JsonNode details = onlyDetails();
        assertThat(details.get("model").asString()).isEqualTo("test-model");
        assertThat(details.get("promptVersion").asString()).isEqualTo(versions.of(FraudAgent.class));
        assertThat(details.get("input")).isEqualTo(mapper.readTree(mapper.writeValueAsString(CASE)));
        assertThat(details.get("output"))
                .isEqualTo(mapper.readTree(mapper.writeValueAsString(AssessmentSteps.toStep(result))));
        assertThat(details.get("durationMs").asLong()).isBetween(0L, 5_000L);
    }

    @Test
    void aFailedCallRecordsTheFixedReasonAndNotTheExceptionMessage() {
        FraudScorer scorer = scorer(fraudCase -> {
            throw new IllegalStateException("secret-model-message");
        });

        assertThatThrownBy(() -> scorer.score(claim, CASE)).isInstanceOf(FraudScoringException.class);

        assertThat(onlyDetails().get("output")).isEqualTo(mapper.valueToTree(AssessmentSteps.reason("fraud")));
        assertThat(auditLog.entriesOf(claim.toString()).getFirst().details()).doesNotContain("secret-model-message");
    }

    @Test
    void anAuditWriteFailureFailsTheScoring() {
        auditLog.failOnWrite();

        assertThatThrownBy(() -> scorer(fraudCase -> ANSWER).score(claim, CASE))
                .isInstanceOf(FraudScoringException.class);
    }
}
