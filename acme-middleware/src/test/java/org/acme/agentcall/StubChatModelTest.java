package org.acme.agentcall;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.acme.llm.StubChatModel;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.output.TokenUsage;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;

@QuarkusTest
class StubChatModelTest {

    @Inject
    TestAgent agent;
    @Inject
    StubChatModel model;

    @BeforeEach
    void setUp() {
        model.reset();
    }

    @AfterAll
    static void releaseModel() {
        io.quarkus.arc.Arc.container().instance(StubChatModel.class).get().release();
    }

    @Test
    void ac1AnswersTheDefaultAnswerOfTheApplication() {
        assertThat(agent.repeat("claim", "hello").text()).isEqualTo("ok");
    }

    @Test
    void ac2ResetRestoresTheDefaultAnswerAndForgetsTheTokens() {
        model.answerWith(() -> "{\"text\":\"changed\"}");
        model.reportTokens(3, 4);
        assertThat(agent.repeat("claim", "hello").text()).isEqualTo("changed");
        assertThat(model.chat(ChatRequest.builder().messages(UserMessage.from("hi")).build()).tokenUsage())
                .isEqualTo(new TokenUsage(3, 4));

        model.reset();

        assertThat(agent.repeat("claim", "hello").text()).isEqualTo("ok");
        assertThat(model.chat(ChatRequest.builder().messages(UserMessage.from("hi")).build()).tokenUsage()).isNull();
    }

    @Test
    void ac3FailMakesTheCallFail() {
        model.fail();

        assertThatThrownBy(() -> agent.repeat("claim", "hello")).isInstanceOf(AgentCallException.class)
                .hasMessage("The agent call failed").cause().isInstanceOf(IllegalStateException.class)
                .hasMessage("model secret message");
    }

    @Test
    void ac3BlockMakesTheCallWaitUntilRelease() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            model.block();
            Future<?> call = executor.submit(() -> model.chat(ChatRequest.builder().messages(UserMessage.from("hi")).build()));
            await().until(() -> !model.requests().isEmpty());
            assertThat(call.isDone()).isFalse();

            model.release();

            assertThat(call.get()).isNotNull();
        } finally {
            executor.shutdownNow();
        }
    }
}
