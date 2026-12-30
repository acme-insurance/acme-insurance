package org.acme.claims.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.eclipse.microprofile.config.ConfigProvider;

import java.util.HashMap;
import java.util.Map;

/**
 * Test helper that tells how far the payments consumer group is behind on the {@code claim-approved} topic.
 */
public final class ClaimApprovedOffsets {

    static final String CONSUMER_GROUP = "acme-claims-payments";

    private ClaimApprovedOffsets() {
    }

    /**
     * Counts the records of the {@code claim-approved} topic that the payments group did not commit yet.
     * A partition without a committed offset counts from its beginning.
     */
    static long unacknowledgedMessages() throws Exception {
        String servers = ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class);
        try (AdminClient admin = AdminClient.create(Map.of(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, servers))) {
            Map<TopicPartition, OffsetAndMetadata> committed = admin.listConsumerGroupOffsets(CONSUMER_GROUP)
                    .partitionsToOffsetAndMetadata().get();
            Map<TopicPartition, OffsetSpec> latest = new HashMap<>();
            Map<TopicPartition, OffsetSpec> earliest = new HashMap<>();
            admin.describeTopics(java.util.List.of(ClaimApprovedMessages.TOPIC)).allTopicNames().get()
                    .get(ClaimApprovedMessages.TOPIC).partitions().forEach(p -> {
                        TopicPartition tp = new TopicPartition(ClaimApprovedMessages.TOPIC, p.partition());
                        latest.put(tp, OffsetSpec.latest());
                        earliest.put(tp, OffsetSpec.earliest());
                    });
            var ends = admin.listOffsets(latest).all().get();
            var starts = admin.listOffsets(earliest).all().get();
            long lag = 0;
            for (TopicPartition tp : latest.keySet()) {
                OffsetAndMetadata offset = committed.get(tp);
                long from = offset != null ? offset.offset() : starts.get(tp).offset();
                lag += ends.get(tp).offset() - from;
            }
            return lag;
        }
    }

    /**
     * Waits until the payments group has committed every record of the {@code claim-approved} topic, so a check made
     * afterwards sees the effect of every message published before the call. Use it instead of a fixed wait when a
     * test checks that a duplicate changed nothing.
     */
    public static void awaitAllAcknowledged() {
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(unacknowledgedMessages()).isZero());
    }
}
