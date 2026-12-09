package org.acme.claims.llm;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Supplier;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

/**
 * Test double that replaces the OpenAI chat model: it never leaves the JVM. Tests can program the answer and read
 * the requests it received.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class StubChatModel implements ChatModel {

    /**
     * Canned answer returned for every request unless a test programs another one.
     */
    public static final String ANSWER = "stubbed answer";

    private final List<ChatRequest> requests = new CopyOnWriteArrayList<>();

    private volatile Function<ChatRequest, String> answer = request -> ANSWER;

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
        requests.clear();
    }

    @Override
    public ChatResponse doChat(ChatRequest request) {
        requests.add(request);
        return ChatResponse.builder().aiMessage(AiMessage.from(answer.apply(request))).build();
    }
}
