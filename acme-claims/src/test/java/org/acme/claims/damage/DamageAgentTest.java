package org.acme.claims.damage;

import java.util.List;

import org.acme.redaction.TermRedactionService;

import org.acme.claims.documents.Document;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DamageAgentTest {

    @Test
    void returnsTheAssessmentOfTheAgent() {
        DamageAssessment expected = new DamageAssessment(DamageType.HAIL, Severity.MODERATE, List.of("roof"), true,
                "Small round dents on the roof.", false);
        DamageAgent agent = (claimId, description, documentIds, photos) -> expected;
        {
            DamageAssessor assessor = new LlmDamageAssessor(agent, new TermRedactionService(() -> List.of()));

            DamageAssessment result = assessor.assess(java.util.UUID.randomUUID(), "Hail on 12 June.",
                    List.of(new Document("DOC-IMG-1", "image/jpeg", new byte[] {1})));

            assertThat(result).isEqualTo(expected);
        }
    }
}
