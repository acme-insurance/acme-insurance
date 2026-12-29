package org.acme.claims.policy;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.claims.KafkaTopic;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

import static org.acme.claims.policy.PolicyChangeMessages.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * A policy change is tried again after a temporary database error, and goes to the dead-letter topic when it is not
 * valid.
 */
@QuarkusTest
class PolicyChangeRetryTest {

    private static final Duration WAIT = Duration.ofSeconds(60);

    @ConfigProperty(name = "acme.policy.dead-letter-topic")
    String deadLetterTopic;

    @Inject
    HoldingPolicyChanges changes;

    @AfterEach
    void removeTheRows() {
        QuarkusTransaction.requiringNew().run(() -> PolicyRow.deleteAll());
    }

    @Test
    void ac4ADatabaseErrorThatPassesLeavesThePolicyAppliedAndNothingInTheDeadLetterTopic() {
        String number = "RETRY-" + UUID.randomUUID();
        changes.holdEventWithKey(null);
        changes.failEventWithKeyOnce(key(number));

        publish(POLICY_TOPIC, key(number), policy(number, "C-1", 300, 10));

        await().atMost(WAIT).untilAsserted(() -> assertThat(
                QuarkusTransaction.requiringNew().call(() -> PolicyRow.findByNumber(number))).isPresent());
        assertThat(changes.log().stream().filter(("start:" + key(number))::equals).count()).isEqualTo(2);
        assertThat(KafkaTopic.recordsWithKey(deadLetterTopic, key(number))).isEmpty();
    }

    @Test
    void ac5AnEventWithoutValueGoesToTheDeadLetterTopicAtTheFirstAttempt() {
        String number = "INVALID-" + UUID.randomUUID();
        changes.holdEventWithKey(null);

        publish(POLICY_TOPIC, key(number), null);

        await().atMost(WAIT).untilAsserted(
                () -> assertThat(KafkaTopic.recordsWithKey(deadLetterTopic, key(number))).hasSize(1));
        assertThat(changes.log().stream().filter(("start:" + key(number))::equals).count()).isEqualTo(1);
    }

    @Test
    void ac5AnEventThatCannotBeReadGoesToTheDeadLetterTopic() {
        String number = "UNREADABLE-" + UUID.randomUUID();

        publish(POLICY_TOPIC, key(number), "not json");

        await().atMost(WAIT).untilAsserted(
                () -> assertThat(KafkaTopic.recordsWithKey(deadLetterTopic, key(number))).hasSize(1));
    }
}
