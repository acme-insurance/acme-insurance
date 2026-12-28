package org.acme.llm;

import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.request.ChatRequest;
import io.smallrye.config.SmallRyeConfigBuilder;
import jakarta.enterprise.inject.Instance;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class StubChatModelResetTest {

    private final StubChatModel stub = new StubChatModel(noListeners(),
            new SmallRyeConfigBuilder().addDefaultInterceptors().addDefaultSources()
                    .withMapping(StubChatModelConfig.class).build().getConfigMapping(StubChatModelConfig.class));

    @SuppressWarnings("unchecked")
    private static Instance<ChatModelListener> noListeners() {
        return (Instance<ChatModelListener>) Proxy.newProxyInstance(StubChatModelResetTest.class.getClassLoader(),
                new Class<?>[] { Instance.class }, (proxy, method, args) -> switch (method.getName()) {
                    case "stream" -> List.<ChatModelListener> of().stream();
                    case "iterator" -> Collections.<ChatModelListener> emptyIterator();
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private final ExecutorService executor = Executors.newCachedThreadPool();

    @AfterEach
    void releaseBlockedCalls() {
        stub.release();
        executor.shutdownNow();
    }

    private Future<?> startBlockedCall() {
        AtomicReference<Thread> caller = new AtomicReference<>();
        Future<?> call = executor.submit(() -> {
            caller.set(Thread.currentThread());
            stub.chat(ChatRequest.builder().messages(UserMessage.from("hello")).build());
        });
        await().until(() -> caller.get() != null && caller.get().getState() == Thread.State.WAITING);
        return call;
    }

    @Test
    void ac1ResetFreesACallBlockedBeforeIt() {
        stub.block();
        Future<?> call = startBlockedCall();

        stub.reset();

        await().until(call::isDone);
        assertThat(call).isDone();
    }

    @Test
    void ac2BlockAfterResetWaitsUntilReleaseIsCalledAgain() {
        stub.block();
        Future<?> before = startBlockedCall();
        stub.reset();
        await().until(before::isDone);

        stub.block();
        Future<?> after = startBlockedCall();
        assertThat(after).isNotDone();

        stub.release();
        await().until(after::isDone);
        assertThat(after).isDone();
    }
}
