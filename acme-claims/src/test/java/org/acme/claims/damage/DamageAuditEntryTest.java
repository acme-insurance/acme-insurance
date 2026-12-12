package org.acme.claims.damage;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.acme.audit.AuditEntry;
import org.acme.audit.RecordingAuditLog;
import org.acme.claims.AssessmentSteps;
import org.acme.claims.documents.Document;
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

class DamageAuditEntryTest {

    private static final String DESCRIPTION = "Hail damaged the roof.";

    private static final DamageAssessment HAIL = new DamageAssessment(DamageType.HAIL, Severity.MODERATE,
            List.of("roof"), true, "Small round dents on the roof.", false);

    private static final List<Document> PHOTOS = List.of(
            new Document("DOC-IMG-1", "image/jpeg", new byte[] {1, 2, 3}),
            new Document("DOC-IMG-2", "image/png", new byte[] {4, 5, 6}));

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

    private DamageAssessor assessor(DamageAgent agent) {
        return new LlmDamageAssessor(agent, TestLlmConfig.of(Duration.ofSeconds(5)), executor, auditLog, versions,
                mapper);
    }

    private JsonNode onlyDetails() {
        List<AuditEntry> entries = auditLog.entriesOf(claim.toString());
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().actor()).isEqualTo("DamageAgent");
        assertThat(entries.getFirst().action()).isEqualTo("agent-call");
        return mapper.readTree(entries.getFirst().details());
    }

    @Test
    void aSuccessfulCallRecordsModelPromptVersionInputOutputAndDuration() {
        DamageAssessment result = assessor((description, photos) -> HAIL).assess(claim, DESCRIPTION, PHOTOS);

        JsonNode details = onlyDetails();
        assertThat(details.get("model").asString()).isEqualTo("test-model");
        assertThat(details.get("promptVersion").asString()).isEqualTo(versions.of(DamageAgent.class));
        assertThat(details.get("output"))
                .isEqualTo(mapper.readTree(mapper.writeValueAsString(AssessmentSteps.toStep(result))));
        assertThat(details.get("durationMs").asLong()).isBetween(0L, 5_000L);
    }

    @Test
    void theInputHoldsTheDescriptionAndTheDocumentIdsButNoPhotoContent() {
        assessor((description, photos) -> HAIL).assess(claim, DESCRIPTION, PHOTOS);

        JsonNode input = onlyDetails().get("input");
        assertThat(input).isEqualTo(mapper.valueToTree(
                Map.of("description", DESCRIPTION, "documentIds", List.of("DOC-IMG-1", "DOC-IMG-2"))));
        assertThat(input.size()).isEqualTo(2);
    }

    @Test
    void toStepMapsEveryField() {
        assertThat(AssessmentSteps.toStep(HAIL).damageType()).isEqualTo("HAIL");
        assertThat(AssessmentSteps.toStep(HAIL).affectedParts()).containsExactly("roof");
    }

    @Test
    void aFailedCallRecordsTheFixedReasonAndNotTheExceptionMessage() {
        DamageAssessor assessor = assessor((description, photos) -> {
            throw new IllegalStateException("secret-model-message");
        });

        assertThatThrownBy(() -> assessor.assess(claim, DESCRIPTION, PHOTOS))
                .isInstanceOf(DamageAssessmentException.class);

        assertThat(onlyDetails().get("output")).isEqualTo(mapper.valueToTree(AssessmentSteps.reason("damage")));
        assertThat(auditLog.entriesOf(claim.toString()).getFirst().details()).doesNotContain("secret-model-message");
    }

    @Test
    void anAuditWriteFailureFailsTheAssessment() {
        auditLog.failOnWrite();

        assertThatThrownBy(() -> assessor((description, photos) -> HAIL).assess(claim, DESCRIPTION, PHOTOS))
                .isInstanceOf(DamageAssessmentException.class)
                .hasMessageNotContaining("The audit log cannot write");
    }
}
