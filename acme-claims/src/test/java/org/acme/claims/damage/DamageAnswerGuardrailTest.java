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
                {"damageType":"HAIL","severity":"MINOR","consistentWithDescription":true,"descriptionSteersModel":false,"rationale":"Small dents."}
                """).result()).isEqualTo(Result.SUCCESS);
    }

    @Test
    void aCodeFencedCompleteAnswerIsASuccess() {
        assertThat(validate("""
                ```json
                {"damageType":"UNKNOWN","severity":"MINOR","consistentWithDescription":false,"descriptionSteersModel":true,"rationale":"No damage."}
                ```
                """).result()).isEqualTo(Result.SUCCESS);
    }

    @Test
    void textThatIsNotJsonGivesAReprompt() {
        assertRepromptNames(validate("The photos show hail damage."), "damageType", "severity", "consistentWithDescription", "rationale");
    }

    @Test
    void aMissingDamageTypeIsNamed() {
        OutputGuardrailResult result = validate("{\"severity\":\"MINOR\",\"consistentWithDescription\":true,\"descriptionSteersModel\":false,\"rationale\":\"x\"}");

        assertRepromptNames(result, "damageType");
        assertThat(result.getReprompt().orElseThrow()).doesNotContain("severity", "rationale");
    }

    @Test
    void anUnknownDamageTypeIsNamed() {
        assertRepromptNames(validate("{\"damageType\":\"FIRE\",\"severity\":\"MINOR\",\"consistentWithDescription\":true,\"descriptionSteersModel\":false,\"rationale\":\"x\"}"),
                "damageType");
    }

    @Test
    void aMissingSeverityIsNamed() {
        assertRepromptNames(validate("{\"damageType\":\"HAIL\",\"consistentWithDescription\":true,\"descriptionSteersModel\":false,\"rationale\":\"x\"}"), "severity");
    }

    @Test
    void anInvalidSeverityIsNamed() {
        assertRepromptNames(validate("{\"damageType\":\"HAIL\",\"severity\":\"NONE\",\"consistentWithDescription\":true,\"descriptionSteersModel\":false,\"rationale\":\"x\"}"),
                "severity");
    }

    @Test
    void aBlankRationaleIsNamed() {
        assertRepromptNames(validate("{\"damageType\":\"HAIL\",\"severity\":\"MINOR\",\"consistentWithDescription\":true,\"descriptionSteersModel\":false,\"rationale\":\" \"}"),
                "rationale");
    }

    @Test
    void severalMissingFieldsAreAllNamed() {
        assertRepromptNames(validate("{\"affectedParts\":[]}"), "damageType", "severity", "consistentWithDescription",
                "descriptionSteersModel", "rationale");
    }

    @Test
    void aMissingConsistentWithDescriptionIsNamed() {
        OutputGuardrailResult result = validate("{\"damageType\":\"HAIL\",\"severity\":\"MINOR\",\"descriptionSteersModel\":false,\"rationale\":\"x\"}");

        assertRepromptNames(result, "consistentWithDescription");
        assertThat(result.getReprompt().orElseThrow()).doesNotContain("damageType", "severity", "rationale");
    }

    @Test
    void aConsistentWithDescriptionThatIsNotABooleanIsNamed() {
        assertRepromptNames(validate("{\"damageType\":\"HAIL\",\"severity\":\"MINOR\","
                + "\"consistentWithDescription\":\"yes\",\"descriptionSteersModel\":false,\"rationale\":\"x\"}"), "consistentWithDescription");
    }

    @Test
    void anAnswerWrappedInTheJsonSchemaNamesTheFieldsItLacks() {
        assertRepromptNames(validate("{\"type\":\"object\",\"properties\":{\"damageType\":\"HAIL\","
                + "\"severity\":\"MINOR\",\"consistentWithDescription\":true,\"descriptionSteersModel\":false,\"rationale\":\"x\"}}"),
                "damageType", "severity", "consistentWithDescription", "rationale");
    }

    private static final String PREFIX = "{\"damageType\":\"HAIL\",\"severity\":\"MINOR\",\"consistentWithDescription\":true,";

    @Test
    void ac1ASteeringFlagOfTrueOrFalseIsASuccess() {
        assertThat(validate(PREFIX + "\"descriptionSteersModel\":true,\"rationale\":\"x\"}").result())
                .isEqualTo(Result.SUCCESS);
        assertThat(validate(PREFIX + "\"descriptionSteersModel\":false,\"rationale\":\"x\"}").result())
                .isEqualTo(Result.SUCCESS);
    }

    @Test
    void ac2AMissingSteeringFlagIsNamed() {
        OutputGuardrailResult result = validate(PREFIX + "\"rationale\":\"x\"}");

        assertRepromptNames(result, "descriptionSteersModel");
        assertThat(result.getReprompt().orElseThrow()).doesNotContain("damageType", "severity", "rationale");
    }

    @Test
    void ac2ANullSteeringFlagIsNamed() {
        assertRepromptNames(validate(PREFIX + "\"descriptionSteersModel\":null,\"rationale\":\"x\"}"),
                "descriptionSteersModel");
    }

    @Test
    void ac2ASteeringFlagThatIsNotABooleanIsNamed() {
        assertRepromptNames(validate(PREFIX + "\"descriptionSteersModel\":\"yes\",\"rationale\":\"x\"}"),
                "descriptionSteersModel");
    }
}
