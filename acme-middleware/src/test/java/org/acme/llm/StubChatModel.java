package org.acme.llm;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.function.Function;
import java.util.function.Supplier;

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
import jakarta.inject.Inject;

/**
 * Test double that replaces the OpenAI chat model: it never leaves the JVM. Tests can program the answer and the reported token
 * usage, make it fail or block, and read the requests it received. It calls the chat model listeners of the application, like a real model.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class StubChatModel implements ChatModel {

    private final List<ChatRequest> requests = new CopyOnWriteArrayList<>();

    private final String defaultAnswer;

    private volatile Function<ChatRequest, String> answer;

    private volatile TokenUsage tokenUsage;

    private volatile CountDownLatch release = new CountDownLatch(1);

    private volatile String servedModel;

    private volatile String requestedModel;

    private volatile boolean failing;

    private volatile boolean blocking;

    private final List<ChatModelListener> listeners;

    /**
     * Creates the stub.
     *
     * @param listeners the chat model listeners of the application
     * @param config the configuration of the stub
     */
    @Inject
    public StubChatModel(Instance<ChatModelListener> listeners, StubChatModelConfig config) {
        this.listeners = listeners.stream().toList();
        this.defaultAnswer = config.defaultAnswer();
        this.answer = request -> defaultAnswer;
    }

    /**
     * Sets how the stub answers the following requests.
     *
     * @param answer computes the text of the answer from the request
     */
    public void answerWith(Function<ChatRequest, String> answer) {
        this.answer = answer;
    }

    /**
     * Programs the answer of the next requests.
     *
     * @param answer supplies the text of each answer
     */
    public void answerWith(Supplier<String> answer) {
        this.answer = request -> answer.get();
    }

    /**
     * Makes the stub report a token usage with every answer. Without it, the answers carry no token usage.
     *
     * @param inputTokens the input tokens reported per answer
     * @param outputTokens the output tokens reported per answer
     */
    public void reportTokens(int inputTokens, int outputTokens) {
        this.tokenUsage = new TokenUsage(inputTokens, outputTokens);
    }

    /**
     * Returns the requests received since the last reset.
     *
     * @return the requests, in arrival order
     */
    public List<ChatRequest> requests() {
        return requests;
    }

    /**
     * Returns the text of every message received since the last reset.
     *
     * @return the received messages
     */
    public List<String> messages() {
        return requests.stream().flatMap(request -> request.messages().stream()).map(Object::toString).toList();
    }

    /**
     * Restores the default answer and forgets the received requests, the reported tokens and the failing, blocking
     * and model name settings. Calls blocked before the reset are freed. A later {@link #block()} waits for a new {@link #release()}.
     */
    public void reset() {
        answer = request -> defaultAnswer;
        tokenUsage = null;
        servedModel = null;
        requestedModel = null;
        failing = false;
        blocking = false;
        CountDownLatch previous = release;
        release = new CountDownLatch(1);
        previous.countDown();
        requests.clear();
    }

    /**
     * Sets the model name the stub reports as served model in its answers.
     *
     * @param name the served model name
     */
    public void servedModel(String name) {
        servedModel = name;
    }

    /**
     * Sets the model name requested by the stub in its default request parameters.
     *
     * @param name the requested model name
     */
    public void requestedModel(String name) {
        requestedModel = name;
    }

    /**
     * Makes the following requests fail.
     */
    public void fail() {
        failing = true;
    }

    /**
     * Makes the following requests wait until {@link #release()} is called.
     */
    public void block() {
        blocking = true;
    }

    /**
     * Frees the requests that wait, so the application does not wait for them at shutdown.
     */
    public void release() {
        release.countDown();
    }

    @Override
    public ChatRequestParameters defaultRequestParameters() {
        String name = requestedModel;
        return name == null ? ChatModel.super.defaultRequestParameters()
                : ChatRequestParameters.builder().modelName(name).build();
    }

    @Override
    public List<ChatModelListener> listeners() {
        return listeners;
    }

    @Override
    public ChatResponse doChat(ChatRequest request) {
        requests.add(request);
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
        return ChatResponse.builder().aiMessage(AiMessage.from(answer.apply(request))).modelName(servedModel)
                .tokenUsage(tokenUsage).build();
    }
}
