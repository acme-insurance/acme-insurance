package org.acme.claims.damage;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.acme.audit.RecordingAuditLog;
import org.acme.claims.documents.Document;
import org.acme.claims.llm.TestLlmConfig;
import org.acme.promptversion.HashedPromptVersions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The audit entry of the damage call holds what the model received: no health term.
 */
class DamageAuditHealthTermTest {

    private static final DamageAssessment HAIL = new DamageAssessment(DamageType.HAIL, Severity.MODERATE,
            List.of("roof"), true, "Small round dents on the roof.", false);

    private final ObjectMapper mapper = new ObjectMapper();
    private final RecordingAuditLog auditLog = new RecordingAuditLog();
    private final UUID claim = UUID.randomUUID();

    private String auditedDescription(String description) {
        DamageAssessor assessor = new LlmDamageAssessor((text, photos) -> HAIL,
                TestLlmConfig.of(Duration.ofSeconds(5)), auditLog, new HashedPromptVersions(), mapper,
                new HealthTermRedactor(() -> List.of("whiplash", "neck")));
        assessor.assess(claim, description, List.of(new Document("DOC-IMG-1", "image/jpeg", new byte[] {1})));
        return mapper.readTree(auditLog.entriesOf(claim.toString()).getFirst().details())
                .get("input").get("description").asString();
    }

    @Test
    void ac1AHealthTermIsRedactedInTheAuditEntry() {
        String audited = auditedDescription("Hail hit the roof and I have whiplash.");

        assertThat(audited).isEqualTo("Hail hit the roof and I have [redacted].");
        assertThat(audited).doesNotContain("whiplash");
    }

    @Test
    void ac2ADescriptionWithoutHealthTermIsAuditedUnchanged() {
        assertThat(auditedDescription("Hail dented the roof.")).isEqualTo("Hail dented the roof.");
    }
}
