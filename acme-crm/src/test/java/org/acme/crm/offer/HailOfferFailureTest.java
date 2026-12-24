package org.acme.crm.offer;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.crm.InteractionEntity;
import org.acme.crm.InteractionOutcome;
import org.acme.crm.llm.StubChatModel;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Tests that a failing offer agent keeps the interaction, and that a redelivered message still gets its offer.
 */
@QuarkusTest
class HailOfferFailureTest {

    private static final String ANSWER = """
            {"text":"Add hail protection to your car policy.",
             "rationale":"Hail claim approved on a car policy without the option."}
            """;

    @Inject
    StubChatModel model;

    @Inject
    AuditLog auditLog;

    @BeforeEach
    void resetModel() {
        model.reset();
    }

    @Test
    void ac1_failingModelKeepsOneInteractionStoresNoOfferAndNothingIsDeadLettered() {
        model.answerWith(() -> {
            throw new IllegalStateException("model down");
        });
        UUID claimId = UUID.randomUUID();
        String message = approved(claimId, "C-1001", "CAR-2024-0042");

        publish(message, UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(interactionsOf(claimId)).hasSize(1));
        awaitAcknowledged(claimId);
        assertThat(interactionsOf(claimId)).hasSize(1);
        assertThat(offersOf(claimId)).isEmpty();
        assertThat(deadLettersContaining(claimId.toString())).isEmpty();
    }

    @Test
    void ac2_failingModelLeavesTheAuditEntryOfTheFailedCall() {
        model.answerWith(() -> {
            throw new IllegalStateException("model down");
        });
        UUID claimId = UUID.randomUUID();

        publish(approved(claimId, "C-1001", "CAR-2024-0042"), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            List<AuditEntry> entries = auditLog.entriesOf(claimId.toString());
            assertThat(entries).hasSize(1);
            assertThat(entries.getFirst().action()).isEqualTo("agent-call");
            assertThat(entries.getFirst().details()).contains("failed");
        });
    }

    @Test
    void ac3_noTransactionIsActiveWhenTheOfferAgentIsCalled() {
        List<Boolean> active = new CopyOnWriteArrayList<>();
        model.answerWith(() -> {
            active.add(QuarkusTransaction.isActive());
            return ANSWER;
        });
        UUID claimId = UUID.randomUUID();

        publish(approved(claimId, "C-1001", "CAR-2024-0042"), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(offersOf(claimId)).hasSize(1));
        assertThat(active).isNotEmpty().containsOnly(false);
    }

    @Test
    void ac4_redeliveryOfAStoredInteractionWithoutOfferStoresTheOffer() {
        model.answerWith(() -> ANSWER);
        UUID claimId = UUID.randomUUID();
        String outboxId = UUID.randomUUID().toString();
        QuarkusTransaction.requiringNew().run(() -> {
            InteractionEntity interaction = new InteractionEntity();
            interaction.outboxId = outboxId;
            interaction.customerId = "C-1001";
            interaction.claimId = claimId;
            interaction.policyNumber = "CAR-2024-0042";
            interaction.outcome = InteractionOutcome.APPROVED;
            interaction.decidedAt = Instant.parse("2026-12-01T10:15:30Z");
            interaction.persist();
        });

        publish(approved(claimId, "C-1001", "CAR-2024-0042"), outboxId);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(offersOf(claimId)).hasSize(1));
        assertThat(interactionsOf(claimId)).hasSize(1);
    }

    @Test
    void ac5_offerThatCannotBeStoredIsDeadLettered() {
        UUID claimId = UUID.randomUUID();
        answerWithClashingOffer(claimId);

        publish(approved(claimId, "C-1001", "CAR-2024-0042"), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertThat(
                deadLettersContaining(claimId.toString())).isNotEmpty());
    }

    @Test
    void ac6_redeliveryAfterAStorageFailureKeepsOneInteractionAndOneOffer() {
        UUID claimId = UUID.randomUUID();
        String outboxId = UUID.randomUUID().toString();
        answerWithClashingOffer(claimId);
        String message = approved(claimId, "C-1001", "CAR-2024-0042");

        publish(message, outboxId);
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertThat(
                deadLettersContaining(claimId.toString())).isNotEmpty());
        QuarkusTransaction.requiringNew().run(() -> HailOfferEntity.delete("claimId", claimId));
        model.answerWith(() -> ANSWER);
        publish(message, outboxId);
        awaitAcknowledged(claimId);

        assertThat(interactionsOf(claimId)).hasSize(1);
        assertThat(offersOf(claimId)).singleElement()
                .satisfies(offer -> assertThat(offer.text).isEqualTo("Add hail protection to your car policy."));
    }

    /**
     * The model answers, but a concurrent delivery has stored an offer for the claim meanwhile, so storing the
     * offer of this delivery hits the unique constraint.
     */
    private void answerWithClashingOffer(UUID claimId) {
        model.answerWith(() -> {
            QuarkusTransaction.requiringNew().run(() -> {
                if (HailOfferEntity.existsByClaimId(claimId)) {
                    return;
                }
                HailOfferEntity other = new HailOfferEntity();
                other.claimId = claimId;
                other.customerId = "C-1001";
                other.policyNumber = "CAR-2024-0042";
                other.text = "Other offer";
                other.rationale = "Other rationale";
                other.status = HailOfferStatus.PROPOSED;
                other.createdAt = Instant.now();
                other.persist();
            });
            return ANSWER;
        });
    }

    /**
     * A later message on the same partition is consumed after the one under test, so once its interaction exists
     * the earlier message was acknowledged or dead-lettered.
     */
    private void awaitAcknowledged(UUID claimId) {
        UUID marker = UUID.randomUUID();
        publish(approved(marker, "C-9101", "P-1"), UUID.randomUUID().toString());
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(interactionsOf(marker)).hasSize(1));
    }

    private static List<InteractionEntity> interactionsOf(UUID claimId) {
        return QuarkusTransaction.requiringNew().call(() -> InteractionEntity.listByClaimId(claimId));
    }

    private static List<HailOfferEntity> offersOf(UUID claimId) {
        return QuarkusTransaction.requiringNew().call(() -> HailOfferEntity.listByClaimId(claimId));
    }

    private static String approved(UUID claimId, String customerId, String policyNumber) {
        return """
                {"claimId":"%s","policyNumber":"%s","customerId":"%s","amount":4800,"currency":"EUR",
                "approvedAt":"2026-12-01T10:15:30Z","incidentType":"HAIL","region":"FR-IDF"}"""
                .formatted(claimId, policyNumber, customerId);
    }

    private static String bootstrapServers() {
        return ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class);
    }

    private static void publish(String json, String outboxId) {
        Map<String, Object> config = Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers(),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(config)) {
            // One fixed key keeps all test messages on one partition, so they are consumed in order.
            ProducerRecord<String, String> record = new ProducerRecord<>("claim-approved", "test-key", json);
            record.headers().add("outbox-id", outboxId.getBytes(StandardCharsets.UTF_8));
            producer.send(record);
            producer.flush();
        }
    }

    private static List<String> deadLettersContaining(String text) {
        String topic = "claim-approved-dlq";
        Map<String, Object> config = Map.of(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers(),
                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false,
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        List<String> found = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(config)) {
            List<TopicPartition> partitions = consumer.partitionsFor(topic, Duration.ofSeconds(10)).stream()
                    .map(info -> new TopicPartition(topic, info.partition())).toList();
            if (partitions.isEmpty()) {
                return found;
            }
            consumer.assign(partitions);
            consumer.seekToBeginning(partitions);
            Map<TopicPartition, Long> ends = consumer.endOffsets(partitions, Duration.ofSeconds(10));
            await().atMost(Duration.ofSeconds(10)).until(() -> {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(100))) {
                    if (record.value().contains(text)) {
                        found.add(record.value());
                    }
                }
                return ends.entrySet().stream().allMatch(end -> consumer.position(end.getKey()) >= end.getValue());
            });
        }
        return found;
    }
}
