package org.acme.agentcall;

import java.util.List;
import java.util.concurrent.CountDownLatch;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.TokenUsage;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.enterprise.inject.Instance;

/**
 * Chat model of the tests: it answers, fails or blocks as told, and keeps the last request.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class StubChatModel implements ChatModel {

    private final List<ChatModelListener> listeners;
    private final CountDownLatch release = new CountDownLatch(1);
    private volatile String answer;
    private volatile String servedModel;
    private volatile boolean failing;
    private volatile boolean blocking;
    private volatile ChatRequest lastRequest;

    public StubChatModel(Instance<ChatModelListener> listeners) {
        this.listeners = listeners.stream().toList();
    }

    /**
     * Back to a model that answers {@code {"text":"ok"}} and reports 11 input and 7 output tokens.
     */
    public void reset() {
        answer = "{\"text\":\"ok\"}";
        servedModel = "gpt-4o-mini-2024-07-18";
        failing = false;
        blocking = false;
        lastRequest = null;
    }

    public void servedModel(String name) {
        servedModel = name;
    }

    public void fail() {
        failing = true;
    }

    public void block() {
        blocking = true;
    }

    /**
     * Frees the calls that wait, so the application does not wait for them at shutdown.
     */
    public void release() {
        release.countDown();
    }

    public ChatRequest lastRequest() {
        return lastRequest;
    }

    @Override
    public ChatRequestParameters defaultRequestParameters() {
        return ChatRequestParameters.builder().modelName("gpt-4o-mini").build();
    }

    @Override
    public List<ChatModelListener> listeners() {
        return listeners;
    }

    @Override
    public ChatResponse doChat(ChatRequest request) {
        lastRequest = request;
        if (failing) {
            throw new IllegalStateException("model secret message");
        }
        if (blocking) {
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted");
            }
        }
        return ChatResponse.builder().aiMessage(AiMessage.from(answer)).modelName(servedModel)
                .tokenUsage(new TokenUsage(11, 7)).build();
    }
}
