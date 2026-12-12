package org.acme.claims.customerview;

import tools.jackson.databind.ObjectMapper;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.guardrail.GuardrailResult;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CustomerAssessmentGuardrailTest {

    private final CustomerAssessmentGuardrail guardrail = new CustomerAssessmentGuardrail(new ObjectMapper());

    private OutputGuardrailResult validate(String answer) {
        return guardrail.validate(AiMessage.from(answer));
    }

    private void assertReprompt(String answer, String missing) {
        OutputGuardrailResult result = validate(answer);

        assertThat(result.isSuccess()).isFalse();
        assertThat(result.isReprompt()).isTrue();
        assertThat(result.getReprompt()).hasValueSatisfying(text -> assertThat(text).contains(missing));
    }

    @Test
    void acceptsAFullAnswer() {
        OutputGuardrailResult result = validate(
                "{\"valueTier\":\"HIGH\",\"retentionRisk\":\"LOW\",\"summary\":\"Loyal customer.\"}");

        assertThat(result.result()).isEqualTo(GuardrailResult.Result.SUCCESS);
    }

    @Test
    void repromptsWithoutValueTier() {
        assertReprompt("{\"retentionRisk\":\"LOW\",\"summary\":\"Loyal customer.\"}", "valueTier");
    }

    @Test
    void repromptsWithoutRetentionRisk() {
        assertReprompt("{\"valueTier\":\"HIGH\",\"summary\":\"Loyal customer.\"}", "retentionRisk");
    }

    @Test
    void repromptsWithoutSummary() {
        assertReprompt("{\"valueTier\":\"HIGH\",\"retentionRisk\":\"LOW\"}", "summary");
    }

    @Test
    void repromptsWithABlankSummary() {
        assertReprompt("{\"valueTier\":\"HIGH\",\"retentionRisk\":\"LOW\",\"summary\":\"  \"}", "summary");
    }

    @Test
    void takesTheObjectMapperThroughItsConstructorAndHasNoStaticMapper() {
        assertThat(CustomerAssessmentGuardrail.class.getConstructors())
                .anySatisfy(c -> assertThat(c.getParameterTypes()).containsExactly(ObjectMapper.class));
        assertThat(Arrays.stream(CustomerAssessmentGuardrail.class.getDeclaredFields()))
                .noneMatch(f -> Modifier.isStatic(f.getModifiers()) && f.getType() == ObjectMapper.class);
    }

    @Test
    void acceptsAFullAnswerWithTheMapperItWasBuiltWith() {
        CustomerAssessmentGuardrail own = new CustomerAssessmentGuardrail(new ObjectMapper());

        OutputGuardrailResult result = own.validate(AiMessage.from(
                "{\"valueTier\":\"HIGH\",\"retentionRisk\":\"LOW\",\"summary\":\"Loyal customer.\"}"));

        assertThat(result.isSuccess()).isTrue();
    }

    private void assertNotAJsonObject(String answer) {
        OutputGuardrailResult result = validate(answer);

        assertThat(result.isReprompt()).isTrue();
        assertThat(result.failures()).hasSize(1);
        assertThat(result.failures().get(0).message()).contains("not a JSON object");
    }

    @Test
    void repromptsWithANonJsonAnswer() {
        assertNotAJsonObject("not json");
    }

    @Test
    void repromptsWithAJsonArray() {
        assertNotAJsonObject("[{\"valueTier\":\"HIGH\"}]");
    }

    @Test
    void repromptsWithAnUnknownValueTier() {
        assertReprompt("{\"valueTier\":\"GOLD\",\"retentionRisk\":\"LOW\",\"summary\":\"Loyal customer.\"}",
                "valueTier");
    }

    @Test
    void repromptsWithAnUnknownRetentionRisk() {
        assertReprompt("{\"valueTier\":\"HIGH\",\"retentionRisk\":\"EXTREME\",\"summary\":\"Loyal customer.\"}",
                "retentionRisk");
    }

    @Test
    void repromptsWithANullSummary() {
        assertReprompt("{\"valueTier\":\"HIGH\",\"retentionRisk\":\"LOW\",\"summary\":null}", "summary");
    }
}
