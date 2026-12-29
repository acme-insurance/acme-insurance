package org.acme.claims.estimate;

import java.util.Map;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.guardrail.GuardrailRequestParams;
import dev.langchain4j.guardrail.GuardrailResult.Result;
import dev.langchain4j.guardrail.OutputGuardrailRequest;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class EstimateTotalGuardrailTest {

    private final EstimateTotalGuardrail guardrail = new EstimateTotalGuardrail(JsonMapper.builder().build());

    private OutputGuardrailResult validate(String estimateText, String total) {
        String answer = "{\"garageName\":\"G\",\"vehiclePlate\":\"P\",\"currency\":\"EUR\",\"total\":" + total
                + ",\"lineItems\":[]}";
        OutputGuardrailRequest request = OutputGuardrailRequest.builder()
                .responseFromLLM(ChatResponse.builder().aiMessage(AiMessage.from(answer)).build())
                .chatRequest(ChatRequest.builder().messages(dev.langchain4j.data.message.UserMessage.from("x")).build())
                .chatExecutor(new dev.langchain4j.guardrail.ChatExecutor() {
                    @Override
                    public ChatResponse execute() {
                        throw new UnsupportedOperationException();
                    }

                    @Override
                    public ChatResponse execute(java.util.List<dev.langchain4j.data.message.ChatMessage> messages) {
                        throw new UnsupportedOperationException();
                    }
                })
                .requestParams(GuardrailRequestParams.builder().userMessageTemplate("Estimate:\n{estimateText}")
                        .variables(Map.of("estimateText", estimateText)).build())
                .build();
        return guardrail.validate(request);
    }

    @ParameterizedTest
    @ValueSource(strings = { "TOTAL: 5,100.00 EUR", "TOTAL: 5.100,00 EUR", "TOTAL: 5 100,00 EUR",
            "TOTAL: 5 100,00 EUR", "TOTAL: 5100 EUR" })
    void ac4EveryWritingOfTheTotalIsAccepted(String estimate) {
        assertThat(validate("GARAGE\n" + estimate, "5100.00").result()).isEqualTo(Result.SUCCESS);
    }

    @ParameterizedTest
    @ValueSource(strings = { "TOTAL: 5,100.00 EUR", "TOTAL: 5.100,00 EUR", "TOTAL: 5 100,00 EUR", "TOTAL: 5100 EUR" })
    void ac4ATotalThatIsNotWrittenGivesAReprompt(String estimate) {
        OutputGuardrailResult result = validate(estimate, "9100.00");

        assertThat(result.isReprompt()).isTrue();
        assertThat(result.getReprompt()).hasValueSatisfying(text -> assertThat(text).contains("not in the estimate"));
    }
}
