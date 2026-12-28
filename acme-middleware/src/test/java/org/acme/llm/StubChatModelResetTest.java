package org.acme.llm;

import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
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

    @AfterEach
    void releaseBlockedCalls() {
        stub.release();
    }

    @Test
    void ac1AfterResetBlockWaitsUntilReleaseIsCalledAgain() {
        stub.block();
        stub.release();
        stub.reset();
        stub.block();

        AtomicReference<Thread> caller = new AtomicReference<>();
        CompletableFuture<?> call = CompletableFuture.runAsync(() -> {
            caller.set(Thread.currentThread());
            stub.chat(ChatRequest.builder().messages(UserMessage.from("hello")).build());
        });

        await().until(() -> caller.get() != null && caller.get().getState() == Thread.State.WAITING);
        assertThat(call).isNotDone();

        stub.release();
        await().until(call::isDone);
        assertThat(call).isCompleted();
    }
}
