package org.acme.claims.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

class LlmCallsTest {

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();

    @AfterAll
    static void shutdown() {
        EXECUTOR.shutdownNow();
    }

    static class TestFailure extends RuntimeException {
        TestFailure(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private static LlmCalls calls(Duration timeout) {
        return new LlmCalls(TestLlmConfig.of(timeout), EXECUTOR);
    }

    @Test
    void returnsTheResultWithinTheTimeout() {
        String result = calls(Duration.ofSeconds(5)).call(() -> "answer", TestFailure::new);

        assertThat(result).isEqualTo("answer");
    }

    @Test
    void cancelsASlowCallAndThrowsTheGivenType() throws Exception {
        AtomicBoolean interrupted = new AtomicBoolean();
        CountDownLatch done = new CountDownLatch(1);

        assertThatThrownBy(() -> calls(Duration.ofMillis(100)).call(() -> {
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException e) {
                interrupted.set(true);
            } finally {
                done.countDown();
            }
            return "late";
        }, TestFailure::new)).isInstanceOf(TestFailure.class).hasMessageContaining("did not answer");

        assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(interrupted).isTrue();
    }

    @Test
    void wrapsAFailureWithItsCause() {
        IllegalStateException cause = new IllegalStateException("boom");

        assertThatThrownBy(() -> calls(Duration.ofSeconds(5)).call(() -> {
            throw cause;
        }, TestFailure::new)).isInstanceOf(TestFailure.class).hasCause(cause);
    }

    @Test
    void allowsATotalDurationLongerThanTheModelTimeoutForOneReprompt() {
        String result = calls(Duration.ofSeconds(1)).call(() -> {
            Thread.sleep(1_500);
            return "reprompted answer";
        }, TestFailure::new);

        assertThat(result).isEqualTo("reprompted answer");
    }

    @Test
    void cancelsACallThatHasNotEndedAfterTwiceTheModelTimeout() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicBoolean interrupted = new AtomicBoolean();
        long start = System.nanoTime();

        assertThatThrownBy(() -> calls(Duration.ofSeconds(1)).call(() -> {
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException e) {
                interrupted.set(true);
            } finally {
                done.countDown();
            }
            return "late";
        }, TestFailure::new)).isInstanceOf(TestFailure.class).hasMessageContaining("did not answer");

        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        assertThat(elapsedMillis).isBetween(1_900L, 3_000L);
        assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(interrupted).isTrue();
    }
}
