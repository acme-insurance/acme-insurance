package org.acme.claims.damage;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.acme.claims.documents.Document;
import org.acme.claims.llm.LlmConfig;
import org.acme.claims.llm.TestLlmConfig;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DamageAgentTest {

    @Test
    void returnsTheAssessmentOfTheAgent() {
        DamageAssessment expected = new DamageAssessment(DamageType.HAIL, Severity.MODERATE, List.of("roof"), true,
                "Small round dents on the roof.", false);
        DamageAgent agent = (description, photos) -> expected;
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            LlmConfig config = TestLlmConfig.of(Duration.ofSeconds(5));
            DamageAssessor assessor = new LlmDamageAssessor(agent, config, executor,
                    new org.acme.audit.RecordingAuditLog(), new org.acme.promptversion.HashedPromptVersions(),
                    new tools.jackson.databind.ObjectMapper());

            DamageAssessment result = assessor.assess(java.util.UUID.randomUUID(), "Hail on 12 June.",
                    List.of(new Document("DOC-IMG-1", "image/jpeg", new byte[] {1})));

            assertThat(result).isEqualTo(expected);
        }
    }

    @Test
    void doesNotKeepTheOldAiServiceName() {
        assertThatThrownBy(() -> Class.forName("org.acme.claims.damage.DamageAiService"))
                .isInstanceOf(ClassNotFoundException.class);
    }
}
