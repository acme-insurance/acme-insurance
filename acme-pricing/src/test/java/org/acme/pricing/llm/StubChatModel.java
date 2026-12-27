package org.acme.pricing.llm;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Supplier;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import org.acme.llm.LlmConfig;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.TokenUsage;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

/**
 * Test double that replaces the OpenAI chat model: it never leaves the JVM. Tests can program the answer and the reported token
 * usage, and read the requests it received. It calls the chat model listeners of the application, like a real model.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class StubChatModel implements ChatModel {

    /**
     * Canned answer returned for every request unless a test programs another one.
     */
    public static final String ANSWER = "{\"level\":\"LOW\",\"rationale\":\"stubbed answer\"}";

    private final List<ChatRequest> requests = new CopyOnWriteArrayList<>();

    private volatile Function<ChatRequest, String> answer = request -> ANSWER;

    private volatile TokenUsage tokenUsage;

    private final List<ChatModelListener> listeners;

    private final String modelName;

    /**
     * Creates the stub.
     *
     * @param listeners the chat model listeners of the application
     * @param config the LLM configuration, for the model name every request asks for
     */
    @Inject
    public StubChatModel(Instance<ChatModelListener> listeners, LlmConfig config) {
        this.listeners = listeners.stream().toList();
        this.modelName = config.modelName();
    }

    @Override
    public ChatRequestParameters defaultRequestParameters() {
        return ChatRequestParameters.builder().modelName(modelName).build();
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
     * Restores the canned answer and forgets the received requests.
     */
    public void reset() {
        answer = request -> ANSWER;
        tokenUsage = null;
        requests.clear();
    }

    @Override
    public List<ChatModelListener> listeners() {
        return listeners;
    }

    @Override
    public ChatResponse doChat(ChatRequest request) {
        requests.add(request);
        return ChatResponse.builder().aiMessage(AiMessage.from(answer.apply(request))).tokenUsage(tokenUsage).build();
    }
}
