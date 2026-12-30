package org.acme.crm;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@QuarkusTest
class DecidedClaimConsumerTest {

    private static final String APPROVED_TOPIC = "claim-approved";
    private static final String REJECTED_TOPIC = "claim-rejected";
    private static final String APPROVED_DLQ = "claim-approved-dlq";
    private static final String REJECTED_DLQ = "claim-rejected-dlq";

    @Test
    void ac2_approvedClaimIsStoredAsApprovedInteraction() {
        UUID claimId = UUID.randomUUID();

        publish(APPROVED_TOPIC, approved(claimId, "C-2001"), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            List<InteractionEntity> interactions = interactionsOf("C-2001");
            assertThat(interactions).hasSize(1);
            InteractionEntity interaction = interactions.getFirst();
            assertThat(interaction.outcome).isEqualTo(InteractionOutcome.APPROVED);
            assertThat(interaction.claimId).isEqualTo(claimId);
            assertThat(interaction.policyNumber).isEqualTo("P-1");
            assertThat(interaction.decidedAt).isEqualTo(java.time.Instant.parse("2026-12-01T10:15:30Z"));
        });
    }

    @Test
    void ac3_rejectedClaimIsStoredAsRejectedInteraction() {
        UUID claimId = UUID.randomUUID();

        publish(REJECTED_TOPIC, rejected(claimId, "C-3001"), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            List<InteractionEntity> interactions = interactionsOf("C-3001");
            assertThat(interactions).hasSize(1);
            assertThat(interactions.getFirst().outcome).isEqualTo(InteractionOutcome.REJECTED);
            assertThat(interactions.getFirst().claimId).isEqualTo(claimId);
        });
    }

    @Test
    void ac4_sameOutboxIdDeliveredTwiceStoresOneInteraction() {
        String outboxId = UUID.randomUUID().toString();
        String first = approved(UUID.randomUUID(), "C-4001");

        publish(APPROVED_TOPIC, first, outboxId);
        publish(APPROVED_TOPIC, first, outboxId);
        // A later message on the same partition proves the duplicate was consumed before the check below.
        publish(APPROVED_TOPIC, approved(UUID.randomUUID(), "C-4002"), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(interactionsOf("C-4002")).hasSize(1));
        assertThat(interactionsOf("C-4001")).hasSize(1);
        // Both deliveries were acknowledged: a nacked duplicate would sit on the dead-letter topic.
        assertThat(deadLettersOnTopicContaining(APPROVED_DLQ, first)).isEmpty();
    }

    @Test
    void ac5_unreadableMessageGoesToDeadLetterTopicAndNextOneIsStored() {
        String garbage = "this is not json";

        publish(APPROVED_TOPIC, garbage, UUID.randomUUID().toString());
        publish(APPROVED_TOPIC, approved(UUID.randomUUID(), "C-5001"), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(interactionsOf("C-5001")).hasSize(1));
        assertThat(deadLetters(APPROVED_DLQ)).contains(garbage);
    }

    @Test
    void ac6_approvedMessageWithoutOutboxIdGoesToDeadLetterTopicAndNextOneIsStored() {
        UUID claimId = UUID.randomUUID();
        String noHeader = approved(claimId, "C-6001");

        publish(APPROVED_TOPIC, noHeader, null);
        publish(APPROVED_TOPIC, approved(UUID.randomUUID(), "C-6002"), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(interactionsOf("C-6002")).hasSize(1));
        assertThat(deadLettersContaining(APPROVED_DLQ, claimId.toString())).isNotEmpty();
        assertThat(interactionsOf("C-6001")).isEmpty();
    }

    @Test
    void ac7_rejectedMessageWithoutOutboxIdGoesToDeadLetterTopic() {
        UUID claimId = UUID.randomUUID();
        String noHeader = rejected(claimId, "C-7001");

        publish(REJECTED_TOPIC, noHeader, null);

        assertThat(deadLettersContaining(REJECTED_DLQ, claimId.toString())).isNotEmpty();
        assertThat(interactionsOf("C-7001")).isEmpty();
    }

    @Test
    void ac8_unreadableRejectedMessageGoesToDeadLetterTopicAndNextOneIsStored() {
        String garbage = "this is not json either";

        publish(REJECTED_TOPIC, garbage, UUID.randomUUID().toString());
        publish(REJECTED_TOPIC, rejected(UUID.randomUUID(), "C-8101"), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(interactionsOf("C-8101")).hasSize(1));
        assertThat(deadLetters(REJECTED_DLQ)).contains(garbage);
    }

    private static List<InteractionEntity> interactionsOf(String customerId) {
        return QuarkusTransaction.requiringNew().call(() -> InteractionEntity.listByCustomerId(customerId));
    }

    private static String approved(UUID claimId, String customerId) {
        return """
                {"claimId":"%s","policyNumber":"P-1","customerId":"%s","amount":4800,"currency":"EUR",
                "approvedAt":"2026-12-01T10:15:30Z"}""".formatted(claimId, customerId);
    }

    private static String rejected(UUID claimId, String customerId) {
        return """
                {"claimId":"%s","policyNumber":"P-1","customerId":"%s","rejectedAt":"2026-12-01T10:15:30Z"}"""
                .formatted(claimId, customerId);
    }

    private static String bootstrapServers() {
        return ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class);
    }

    private static void publish(String topic, String json, String outboxId) {
        Map<String, Object> config = Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers(),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(config)) {
            // One fixed key keeps all test messages on one partition, so they are consumed in order.
            ProducerRecord<String, String> record = new ProducerRecord<>(topic, "test-key", json);
            if (outboxId != null) {
                record.headers().add("outbox-id", outboxId.getBytes(StandardCharsets.UTF_8));
            }
            producer.send(record);
            producer.flush();
        }
    }

    private static List<String> deadLetters(String topic) {
        return deadLettersMatching(topic, values -> !values.isEmpty());
    }

    private static List<String> deadLettersOnTopicContaining(String topic, String payload) {
        Map<String, Object> config = Map.of(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers(),
                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false,
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        List<String> found = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(config)) {
            // Read the records the topic holds now, up to its end offsets, instead of polling for a fixed time.
            List<TopicPartition> partitions = consumer.partitionsFor(topic, Duration.ofSeconds(10)).stream()
                    .map(info -> new TopicPartition(topic, info.partition())).toList();
            if (partitions.isEmpty()) {
                // The topic does not exist yet: nothing was dead-lettered.
                return found;
            }
            consumer.assign(partitions);
            consumer.seekToBeginning(partitions);
            Map<TopicPartition, Long> ends = consumer.endOffsets(partitions, Duration.ofSeconds(10));
            await().atMost(Duration.ofSeconds(10)).until(() -> {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(100))) {
                    if (record.value().equals(payload)) {
                        found.add(record.value());
                    }
                }
                return ends.entrySet().stream().allMatch(end -> consumer.position(end.getKey()) >= end.getValue());
            });
        }
        return found;
    }

    private static List<String> deadLettersContaining(String topic, String expected) {
        return deadLettersMatching(topic, values -> values.stream().anyMatch(value -> value.contains(expected)));
    }

    private static List<String> deadLettersMatching(String topic,
            java.util.function.Predicate<List<String>> done) {
        Map<String, Object> config = Map.of(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        List<String> values = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(config)) {
            consumer.subscribe(List.of(topic));
            await().atMost(Duration.ofSeconds(30)).until(() -> {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(500))) {
                    values.add(record.value());
                }
                return done.test(values);
            });
        }
        return values;
    }
}
