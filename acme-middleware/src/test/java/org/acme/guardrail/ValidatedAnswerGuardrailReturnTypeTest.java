package org.acme.guardrail;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.guardrail.ChatExecutor;
import dev.langchain4j.guardrail.GuardrailRequestParams;
import dev.langchain4j.guardrail.OutputGuardrailRequest;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import dev.langchain4j.invocation.InvocationContext;
import dev.langchain4j.model.chat.response.ChatResponse;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit test of the return type lookup of the guardrail. It needs no CDI wiring: the lookup of the AI Service
 * interface is a function passed to the guardrail.
 */
class ValidatedAnswerGuardrailReturnTypeTest {

    record Answer(String text) {
    }

    interface SingleAgent {
        Answer answer();
    }

    interface OverloadedAgent {
        Answer answer(String question);

        String answer(Integer question);
    }

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private static OutputGuardrailRequest request(Class<?> service, String method, List<Object> arguments) {
        InvocationContext context = InvocationContext.builder().interfaceName(service.getName())
                .methodName(method).methodArguments(arguments).chatMemoryId("memory").timestampNow().build();
        ChatExecutor executor = new ChatExecutor() {
            @Override
            public ChatResponse execute() {
                throw new UnsupportedOperationException();
            }

            @Override
            public ChatResponse execute(List<ChatMessage> messages) {
                throw new UnsupportedOperationException();
            }
        };
        return OutputGuardrailRequest.builder().chatExecutor(executor)
                .responseFromLLM(ChatResponse.builder().aiMessage(AiMessage.from("{\"text\":\"hello\"}")).build())
                .requestParams(GuardrailRequestParams.builder().userMessageTemplate("t")
                        .variables(java.util.Map.of()).invocationContext(context).build()).build();
    }

    @Test
    void ac1TheInterfaceIsLookedUpOnceForTwoCalls() {
        AtomicInteger lookups = new AtomicInteger();
        Function<String, Class<?>> lookup = name -> {
            lookups.incrementAndGet();
            return SingleAgent.class;
        };
        ValidatedAnswerGuardrail guardrail = new ValidatedAnswerGuardrail(JsonMapper.builder().build(), validator,
                lookup);

        OutputGuardrailResult first = guardrail.validate(request(SingleAgent.class, "answer", List.of()));
        OutputGuardrailResult second = guardrail.validate(request(SingleAgent.class, "answer", List.of()));

        assertThat(first.isSuccess()).isTrue();
        assertThat(second.isSuccess()).isTrue();
        assertThat(first.successfulResult()).isEqualTo(new Answer("hello"));
        assertThat(lookups).hasValue(1);
    }

    @Test
    void ac2OverloadsWithDifferentReturnTypesAreNamedInTheError() {
        AtomicInteger lookups = new AtomicInteger();
        Function<String, Class<?>> lookup = name -> {
            lookups.incrementAndGet();
            return OverloadedAgent.class;
        };
        ValidatedAnswerGuardrail guardrail = new ValidatedAnswerGuardrail(JsonMapper.builder().build(), validator,
                lookup);
        OutputGuardrailRequest request = request(OverloadedAgent.class, "answer", List.of("question"));

        assertThatThrownBy(() -> guardrail.validate(request)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(OverloadedAgent.class.getName()).hasMessageContaining("answer")
                .hasMessageContaining("different return types");
        assertThatThrownBy(() -> guardrail.validate(request)).isInstanceOf(IllegalStateException.class);
        assertThat(lookups).hasValue(2);
    }
}
