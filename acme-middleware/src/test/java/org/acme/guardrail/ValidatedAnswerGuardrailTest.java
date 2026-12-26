package org.acme.guardrail;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.guardrail.config.OutputGuardrailsConfig;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.UserMessage;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs a real AI Service against a scripted chat model, with the guardrail set to ask again once.
 */
class ValidatedAnswerGuardrailTest {

    record Offer(@NotBlank String text, int price) {
    }

    interface OfferAgent {

        @UserMessage("Write an offer")
        Offer offer();
    }

    /**
     * Chat model that gives the scripted answers in order, then repeats the last one, and keeps the requests.
     */
    static class ScriptedModel implements ChatModel {

        final List<ChatRequest> requests = new CopyOnWriteArrayList<>();

        private final List<String> answers;

        ScriptedModel(String... answers) {
            this.answers = new ArrayList<>(List.of(answers));
        }

        @Override
        public ChatResponse doChat(ChatRequest request) {
            requests.add(request);
            int index = Math.min(requests.size(), answers.size()) - 1;
            return ChatResponse.builder().aiMessage(AiMessage.from(answers.get(index))).build();
        }
    }

    private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

    private static OfferAgent agent(ScriptedModel model) {
        return AiServices.builder(OfferAgent.class)
                .chatModel(model)
                .outputGuardrails(new ValidatedAnswerGuardrail(JsonMapper.builder().build(), VALIDATOR))
                .outputGuardrailsConfig(OutputGuardrailsConfig.builder().maxRetries(2).build())
                .build();
    }

    @Test
    void ac1ARespectfulAnswerIsAcceptedAfterOneRequest() {
        ScriptedModel model = new ScriptedModel("{\"text\":\"Good offer\",\"price\":10}");

        Offer offer = agent(model).offer();

        assertThat(offer).isEqualTo(new Offer("Good offer", 10));
        assertThat(model.requests).hasSize(1);
    }

    @Test
    void ac2ABlankFieldIsNamedInTheSecondRequest() {
        ScriptedModel model = new ScriptedModel("{\"text\":\"  \",\"price\":10}", "{\"text\":\"Fixed\",\"price\":10}");

        Offer offer = agent(model).offer();

        assertThat(offer).isEqualTo(new Offer("Fixed", 10));
        assertThat(model.requests).hasSize(2);
        List<ChatMessage> messages = model.requests.get(1).messages();
        String lastMessage = ((dev.langchain4j.data.message.UserMessage) messages.get(messages.size() - 1))
                .singleText();
        assertThat(lastMessage).contains("These fields are invalid: text.").doesNotContain("price");
    }

    @Test
    void ac3AnAnswerThatIsNotJsonIsAskedAgain() {
        ScriptedModel model = new ScriptedModel("not json", "{\"text\":\"Fixed\",\"price\":10}");

        Offer offer = agent(model).offer();

        assertThat(offer).isEqualTo(new Offer("Fixed", 10));
        assertThat(model.requests).hasSize(2);
    }

    @Test
    void ac4ACallThatNeverGetsAValidAnswerFailsAfterTwoRequests() {
        ScriptedModel model = new ScriptedModel("not json");

        assertThatThrownBy(() -> agent(model).offer()).isInstanceOf(RuntimeException.class);
        assertThat(model.requests).hasSize(2);
    }
}
