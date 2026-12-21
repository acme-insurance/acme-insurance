package org.acme.tokenusage;

import java.util.List;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.TokenUsage;
import dev.langchain4j.service.AiServices;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The token usage scope with the listener and an AI Service on a stub model, without any application.
 */
class TokenUsageScopeTest {

    /**
     * Interface of the AI Service under test.
     */
    interface Assistant {

        String chat(String message);
    }

    private record StubModel(TokenUsage usage) implements ChatModel {

        @Override
        public List<ChatModelListener> listeners() {
            return List.of(new TokenUsageListener());
        }

        @Override
        public ChatResponse doChat(ChatRequest request) {
            return ChatResponse.builder().aiMessage(AiMessage.from("ok")).tokenUsage(usage).build();
        }
    }

    @Test
    void ac4TheScopeReturnsTheUsageTheModelReported() {
        Assistant assistant = AiServices.create(Assistant.class, new StubModel(new TokenUsage(120, 30)));

        try (TokenUsageScope scope = TokenUsageScope.open()) {
            assistant.chat("hello");
            assistant.chat("hello again");

            assertThat(scope.usage()).isEqualTo(new TokenUsageDetails(240, 60));
        }
    }

    @Test
    void ac4TheScopeReturnsNullWhenTheModelReportedNoUsage() {
        Assistant assistant = AiServices.create(Assistant.class, new StubModel(null));

        try (TokenUsageScope scope = TokenUsageScope.open()) {
            assistant.chat("hello");

            assertThat(scope.usage()).isNull();
        }
    }
}
