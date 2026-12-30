package org.acme.agentcall;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.acme.audit.AuditLog;
import org.acme.llm.StubChatModel;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;

@QuarkusTest
@TestProfile(AgentCallLimitProfile.class)
class AgentCallLimitTest {

    /** The timeout of {@link TestAgent#repeatWithShortTimeout}. */
    private static final Duration SHORT_TIMEOUT = Duration.ofMillis(200);

    @Inject
    TestAgent agent;
    @Inject
    StubChatModel model;
    @Inject
    AgentCallLimiter limiter;
    @Inject
    AuditLog auditLog;

    private ExecutorService executor;

    @BeforeEach
    void setUp() {
        model.reset();
        // Calls of the previous test may still give their slots back.
        await().atMost(Duration.ofSeconds(30)).until(() -> limiter.running() == 0);
        executor = Executors.newFixedThreadPool(8);
    }

    @AfterEach
    void tearDown() {
        model.release();
        executor.shutdownNow();
    }

    @AfterAll
    static void releaseModel() {
        io.quarkus.arc.Arc.container().instance(StubChatModel.class).get().release();
    }

    @Test
    void ac1WithALimitOfTwoFiveCallsLeaveTwoRequestsRunningAndThreeCallsWaiting() throws Exception {
        model.block();
        List<Future<TestAnswer>> calls = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            calls.add(executor.submit(() -> agent.repeat(UUID.randomUUID().toString(), "hello")));
        }

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(limiter.running()).isEqualTo(2);
            assertThat(limiter.waiting()).isEqualTo(3);
            assertThat(model.requests()).hasSize(2);
        });

        model.release();
        for (Future<TestAnswer> call : calls) {
            assertThat(call.get().text()).isEqualTo("ok");
        }
        assertThat(model.requests()).hasSize(5);
    }

    @Test
    void ac2ACallThatWaitedLongerThanTheCallTimeoutForASlotSucceeds() throws Exception {
        limiter.acquire();
        limiter.acquire();
        Future<TestAnswer> call;
        try {
            call = executor.submit(() -> agent.repeatWithShortTimeout(UUID.randomUUID().toString(), "hello"));
            await().atMost(Duration.ofSeconds(30)).until(() -> limiter.waiting() == 1);
            long waitingSince = System.nanoTime();
            await().atMost(Duration.ofSeconds(30)).until(
                    () -> Duration.ofNanos(System.nanoTime() - waitingSince).compareTo(SHORT_TIMEOUT.multipliedBy(3)) > 0);
            assertThat(call.isDone()).isFalse();
        } finally {
            limiter.release();
            limiter.release();
        }

        assertThat(call.get().text()).isEqualTo("ok");
    }

    @Test
    void ac1ALowPriorityCallIsShedWhenNormalCallsTakeEverySlot() throws Exception {
        model.block();
        for (int i = 0; i < 2; i++) {
            executor.submit(() -> agent.repeat(UUID.randomUUID().toString(), "hello"));
        }
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(limiter.running()).isEqualTo(2);
            assertThat(model.requests()).hasSize(2);
        });
        String subject = UUID.randomUUID().toString();

        assertThatThrownBy(() -> agent.repeatLowPriority(subject, "hello")).isInstanceOf(AgentCallShedException.class)
                .isInstanceOf(AgentCallException.class);

        assertThat(model.requests()).hasSize(2);
        assertThat(auditLog.entriesOf(subject)).singleElement()
                .satisfies(entry -> assertThat(entry.details()).contains("\"output\":{\"shed\":true}"));
    }

    @Test
    void ac2ASecondLowPriorityCallIsShedWhenTheLowPriorityLimitIsReached() throws Exception {
        model.block();
        executor.submit(() -> agent.repeatLowPriority(UUID.randomUUID().toString(), "hello"));
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(model.requests()).hasSize(1));

        assertThatThrownBy(() -> agent.repeatLowPriority(UUID.randomUUID().toString(), "hello"))
                .isInstanceOf(AgentCallShedException.class);

        assertThat(limiter.running()).isEqualTo(1);
        assertThat(model.requests()).hasSize(1);
    }

    @Test
    void ac3ALowPriorityCallRunsAndIsAuditedWhenASlotIsFree() {
        String subject = UUID.randomUUID().toString();

        TestAnswer answer = agent.repeatLowPriority(subject, "hello");

        assertThat(answer.text()).isEqualTo("ok");
        assertThat(auditLog.entriesOf(subject)).singleElement().satisfies(entry -> {
            assertThat(entry.action()).isEqualTo("agent-call");
            assertThat(entry.details()).contains("\"text\":\"ok\"");
        });
        assertThat(limiter.running()).isZero();
    }

    @Test
    void aLowPriorityCallGivesItsLowSlotBack() {
        agent.repeatLowPriority(UUID.randomUUID().toString(), "one");

        assertThat(agent.repeatLowPriority(UUID.randomUUID().toString(), "two").text()).isEqualTo("ok");
    }
}
