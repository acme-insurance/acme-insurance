package org.acme.claims;

import org.awaitility.core.ConditionTimeoutException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

/**
 * The failure of {@link KafkaTopic#records} when the topic cannot be read. Nothing listens on the broker address, so
 * every read fails.
 */
class KafkaTopicTest {

    private static final String UNREACHABLE = "localhost:1";
    private static final Duration SHORT = Duration.ofMillis(200);

    @Test
    void ac1AReadThatCannotFinishIsRetriedUntilTheAwaitTimeout() {
        AtomicInteger calls = new AtomicInteger();

        assertThatThrownBy(() -> await().atMost(Duration.ofSeconds(3)).untilAsserted(() -> {
            calls.incrementAndGet();
            KafkaTopic.records("some-topic", record -> true, UNREACHABLE, SHORT);
        })).isInstanceOf(ConditionTimeoutException.class);

        assertThat(calls.get()).isGreaterThan(1);
    }

    @Test
    void ac2TheTimeoutFailureNamesTheTopicAndTheUnreadCondition() {
        assertThatThrownBy(() -> await().atMost(Duration.ofSeconds(1)).untilAsserted(
                () -> KafkaTopic.records("claim-approved-x", record -> true, UNREACHABLE, SHORT)))
                .isInstanceOf(ConditionTimeoutException.class)
                .hasMessageContaining("claim-approved-x")
                .hasMessageContaining("Could not read topic");
    }
}
