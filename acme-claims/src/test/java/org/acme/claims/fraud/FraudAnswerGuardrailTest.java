package org.acme.claims.fraud;

import tools.jackson.databind.json.JsonMapper;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.guardrail.GuardrailResult.Result;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FraudAnswerGuardrailTest {

    private final FraudAnswerGuardrail guardrail = new FraudAnswerGuardrail(JsonMapper.builder().build());

    private OutputGuardrailResult validate(String answer) {
        return guardrail.validate(AiMessage.from(answer));
    }

    @Test
    void aCompleteAnswerIsASuccess() {
        OutputGuardrailResult result = validate("""
                {"level":"LOW","signals":[],"rationale":"Nothing stands out."}
                """);

        assertThat(result.result()).isEqualTo(Result.SUCCESS);
        assertThat(result.successfulResult()).isInstanceOf(FraudAssessment.class);
    }

    @Test
    void aBlankRationaleGivesAReprompt() {
        OutputGuardrailResult result = validate("""
                {"level":"LOW","signals":[],"rationale":"  "}
                """);

        assertThat(result.isReprompt()).isTrue();
        assertThat(result.getReprompt()).hasValueSatisfying(text -> assertThat(text).containsIgnoringCase("rationale"));
    }

    @Test
    void aMissingRationaleGivesAReprompt() {
        OutputGuardrailResult result = validate("""
                {"level":"LOW","signals":[]}
                """);

        assertThat(result.isReprompt()).isTrue();
        assertThat(result.getReprompt()).hasValueSatisfying(text -> assertThat(text).containsIgnoringCase("rationale"));
    }

    @Test
    void aMissingLevelGivesAReprompt() {
        OutputGuardrailResult result = validate("""
                {"signals":[],"rationale":"Nothing stands out."}
                """);

        assertThat(result.isReprompt()).isTrue();
        assertThat(result.getReprompt()).hasValueSatisfying(text -> assertThat(text).containsIgnoringCase("level"));
    }
}
