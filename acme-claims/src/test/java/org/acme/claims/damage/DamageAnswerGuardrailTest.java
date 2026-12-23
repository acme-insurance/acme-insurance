package org.acme.claims.damage;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.guardrail.GuardrailResult.Result;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class DamageAnswerGuardrailTest {

    private final DamageAnswerGuardrail guardrail = new DamageAnswerGuardrail(JsonMapper.builder().build());

    private OutputGuardrailResult validate(String answer) {
        return guardrail.validate(AiMessage.from(answer));
    }

    private void assertRepromptNames(OutputGuardrailResult result, String... fields) {
        assertThat(result.isReprompt()).isTrue();
        assertThat(result.getReprompt()).hasValueSatisfying(text -> assertThat(text).contains(fields));
    }

    @Test
    void aCompleteAnswerIsASuccess() {
        assertThat(validate("""
                {"damageType":"HAIL","severity":"MINOR","rationale":"Small dents."}
                """).result()).isEqualTo(Result.SUCCESS);
    }

    @Test
    void aCodeFencedCompleteAnswerIsASuccess() {
        assertThat(validate("""
                ```json
                {"damageType":"UNKNOWN","severity":"MINOR","rationale":"No damage."}
                ```
                """).result()).isEqualTo(Result.SUCCESS);
    }

    @Test
    void textThatIsNotJsonGivesAReprompt() {
        assertRepromptNames(validate("The photos show hail damage."), "damageType", "severity", "rationale");
    }

    @Test
    void aMissingDamageTypeIsNamed() {
        OutputGuardrailResult result = validate("{\"severity\":\"MINOR\",\"rationale\":\"x\"}");

        assertRepromptNames(result, "damageType");
        assertThat(result.getReprompt().orElseThrow()).doesNotContain("severity", "rationale");
    }

    @Test
    void anUnknownDamageTypeIsNamed() {
        assertRepromptNames(validate("{\"damageType\":\"FIRE\",\"severity\":\"MINOR\",\"rationale\":\"x\"}"),
                "damageType");
    }

    @Test
    void aMissingSeverityIsNamed() {
        assertRepromptNames(validate("{\"damageType\":\"HAIL\",\"rationale\":\"x\"}"), "severity");
    }

    @Test
    void anInvalidSeverityIsNamed() {
        assertRepromptNames(validate("{\"damageType\":\"HAIL\",\"severity\":\"NONE\",\"rationale\":\"x\"}"),
                "severity");
    }

    @Test
    void aBlankRationaleIsNamed() {
        assertRepromptNames(validate("{\"damageType\":\"HAIL\",\"severity\":\"MINOR\",\"rationale\":\" \"}"),
                "rationale");
    }

    @Test
    void severalMissingFieldsAreAllNamed() {
        assertRepromptNames(validate("{\"affectedParts\":[]}"), "damageType", "severity", "rationale");
    }
}
