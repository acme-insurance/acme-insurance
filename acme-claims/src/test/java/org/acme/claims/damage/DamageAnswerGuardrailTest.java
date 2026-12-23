package org.acme.claims.damage;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.guardrail.GuardrailResult.Result;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class DamageAnswerGuardrailTest {

    private static final String VALID = """
            {"damageType":"HAIL","severity":"MODERATE","affectedParts":["roof"],"consistentWithDescription":true,
             "rationale":"Small round dents."}
            """;

    private final DamageAnswerGuardrail guardrail = new DamageAnswerGuardrail(JsonMapper.builder().build());

    private OutputGuardrailResult validate(String answer) {
        return guardrail.validate(AiMessage.from(answer));
    }

    private void assertReprompt(String answer) {
        OutputGuardrailResult result = validate(answer);

        assertThat(result.isReprompt()).isTrue();
        assertThat(result.getReprompt()).hasValueSatisfying(text -> assertThat(text).isNotBlank());
    }

    @Test
    void ac2ACompleteAnswerIsASuccessWithTheAssessment() {
        OutputGuardrailResult result = validate(VALID);

        assertThat(result.result()).isEqualTo(Result.SUCCESS);
        assertThat(result.successfulResult()).isInstanceOfSatisfying(DamageAssessment.class, assessment -> {
            assertThat(assessment.damageType()).isEqualTo(DamageType.HAIL);
            assertThat(assessment.severity()).isEqualTo(Severity.MODERATE);
            assertThat(assessment.consistentWithDescription()).isTrue();
        });
    }

    @Test
    void ac2ACodeFencedAnswerIsASuccess() {
        assertThat(validate("```json\n" + VALID + "\n```").result()).isEqualTo(Result.SUCCESS);
    }

    @Test
    void ac2AnAnswerThatIsNotJsonGivesAReprompt() {
        assertReprompt("The photos show hail damage.");
    }

    @Test
    void ac2AnAnswerWrappedInTheJsonSchemaGivesAReprompt() {
        assertReprompt("""
                {"type":"object","properties":{"damageType":"HAIL","severity":"MODERATE","affectedParts":["roof"],
                 "consistentWithDescription":true,"rationale":"Small round dents."}}
                """);
    }

    @Test
    void ac2AMissingDamageTypeGivesAReprompt() {
        assertReprompt(VALID.replace("\"damageType\":\"HAIL\",", ""));
    }

    @Test
    void ac2ANullDamageTypeGivesAReprompt() {
        assertReprompt(VALID.replace("\"HAIL\"", "null"));
    }

    @Test
    void ac2AnUnknownDamageTypeValueGivesAReprompt() {
        assertReprompt(VALID.replace("HAIL", "FIRE"));
    }

    @Test
    void ac2AMissingSeverityGivesAReprompt() {
        assertReprompt(VALID.replace("\"severity\":\"MODERATE\",", ""));
    }

    @Test
    void ac2AnUnknownSeverityValueGivesAReprompt() {
        assertReprompt(VALID.replace("MODERATE", "HUGE"));
    }

    @Test
    void ac2AMissingConsistentWithDescriptionGivesAReprompt() {
        assertReprompt(VALID.replace("\"consistentWithDescription\":true,", ""));
    }

    @Test
    void ac2ANullConsistentWithDescriptionGivesAReprompt() {
        assertReprompt(VALID.replace("\"consistentWithDescription\":true", "\"consistentWithDescription\":null"));
    }

    @Test
    void ac2AMissingRationaleGivesAReprompt() {
        assertReprompt(VALID.replace(",\n             \"rationale\":\"Small round dents.\"", ""));
    }

    @Test
    void ac2ABlankRationaleGivesAReprompt() {
        assertReprompt(VALID.replace("Small round dents.", "  "));
    }
}
