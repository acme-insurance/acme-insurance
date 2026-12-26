package org.acme.claims.policy;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.reactive.messaging.kafka.KafkaClientService;
import jakarta.inject.Inject;
import org.acme.claims.KafkaTopic;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.acme.claims.policy.PolicyChangeMessages.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The policy-policies channel never handles two events at the same time. The test holds the first event inside the
 * test double, publishes a second one, waits until the consumer has fetched it, and only then releases the first.
 * If the channel handed the second event over while the first is held, the double has seen both calls by then.
 */
@QuarkusTest
class PolicyEventOverlapTest {

    private static final Duration WAIT = Duration.ofSeconds(60);

    @Inject
    HoldingPolicyChanges changes;

    @Inject
    KafkaClientService kafka;

    @AfterEach
    void removeTheRows() {
        QuarkusTransaction.requiringNew().run(() -> PolicyRow.deleteAll());
    }

    @AfterAll
    static void releaseTheHeldEvent() {
        io.quarkus.arc.Arc.container().instance(HoldingPolicyChanges.class).get().release();
    }

    @Test
    void ac1AndAc2TwoEventsNeverRunAtOnceAndTheFirstEndsBeforeTheSecondStarts() throws Exception {
        String first = "OVERLAP-1-" + UUID.randomUUID();
        String second = "OVERLAP-2-" + UUID.randomUUID();
        changes.holdEventWithKey(key(first));

        publish(POLICY_TOPIC, key(first), policy(first, "C-1", 300, 10));
        changes.awaitHeld();
        publish(POLICY_TOPIC, key(second), policy(second, "C-1", 300, 11));

        TopicPartition secondPartition = secondPartition(second);
        long secondOffset = KafkaTopic.recordsWithKey(POLICY_TOPIC, key(second)).getFirst().offset();
        await().atMost(WAIT).untilAsserted(() -> assertThat(position(secondPartition)).isGreaterThan(secondOffset));
        assertThat(changes.isHolding()).isTrue();

        changes.release();
        await().atMost(WAIT).untilAsserted(() -> assertThat(changes.log())
                .contains("end:" + key(first), "end:" + key(second)));

        assertThat(changes.highestConcurrency()).as("calls at the same time").isEqualTo(1);
        List<String> log = changes.log();
        assertThat(log.indexOf("end:" + key(first))).isLessThan(log.indexOf("start:" + key(second)));
    }

    private static TopicPartition secondPartition(String number) {
        return new TopicPartition(POLICY_TOPIC, KafkaTopic.recordsWithKey(POLICY_TOPIC, key(number)).getFirst()
                .partition());
    }

    private long position(TopicPartition partition) {
        Map<TopicPartition, Long> positions = kafka.<String, String>getConsumer("policy-policies").getPositions()
                .await().atMost(WAIT);
        return positions.getOrDefault(partition, -1L);
    }
}
