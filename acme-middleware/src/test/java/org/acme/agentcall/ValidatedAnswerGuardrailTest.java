package org.acme.agentcall;

import java.util.List;

import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.guardrail.OutputGuardrailException;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.llm.StubChatModel;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs a real AI Service against the scripted stub chat model, with the guardrail set to ask again once. It is a
 * {@code @QuarkusTest} because Quarkus LangChain4j builds AI Services through the Arc container.
 */
@QuarkusTest
class ValidatedAnswerGuardrailTest {

    @Inject
    OfferAgent agent;
    @Inject
    StubChatModel model;

    @BeforeEach
    void setUp() {
        model.reset();
    }

    /**
     * Gives these answers in order, one per request, and repeats the last one after that.
     */
    private void script(String... answers) {
        model.answerWith(request -> answers[Math.min(model.requests().size(), answers.length) - 1]);
    }

    @AfterAll
    static void releaseModel() {
        io.quarkus.arc.Arc.container().instance(StubChatModel.class).get().release();
    }

    @Test
    void ac1ARespectfulAnswerIsAcceptedAfterOneRequest() {
        script("{\"text\":\"Good offer\",\"price\":10}");

        Offer offer = agent.offer();

        assertThat(offer).isEqualTo(new Offer("Good offer", 10));
        assertThat(model.requests()).hasSize(1);
    }

    @Test
    void ac2ABlankFieldIsNamedInTheSecondRequest() {
        script("{\"text\":\"  \",\"price\":10}", "{\"text\":\"Fixed\",\"price\":10}");

        Offer offer = agent.offer();

        assertThat(offer).isEqualTo(new Offer("Fixed", 10));
        assertThat(model.requests()).hasSize(2);
        List<ChatMessage> messages = model.requests().get(1).messages();
        String lastMessage = ((UserMessage) messages.get(messages.size() - 1)).singleText();
        assertThat(lastMessage).contains("These fields are invalid: text.").doesNotContain("price");
    }

    @Test
    void ac3AnAnswerThatIsNotJsonIsAskedAgain() {
        script("not json", "{\"text\":\"Fixed\",\"price\":10}");

        Offer offer = agent.offer();

        assertThat(offer).isEqualTo(new Offer("Fixed", 10));
        assertThat(model.requests()).hasSize(2);
    }

    @Test
    void ac4ACallThatNeverGetsAValidAnswerFailsAfterTwoRequests() {
        script("not json");

        assertThatThrownBy(() -> agent.offer()).isInstanceOf(OutputGuardrailException.class)
                .hasMessageContaining("The answer is not valid JSON");
        assertThat(model.requests()).hasSize(2);
    }
}
