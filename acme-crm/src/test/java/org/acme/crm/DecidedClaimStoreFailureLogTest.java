package org.acme.crm;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.crm.llm.StubChatModel;
import org.acme.crm.offer.HailOfferEntity;
import org.acme.crm.offer.HailOfferStatus;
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
import org.junit.jupiter.api.AfterEach;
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
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Tests that the error log of a failed decided claim names the step that failed, and that the failure still goes to
 * the dead-letter topic.
 */
@QuarkusTest
class DecidedClaimStoreFailureLogTest {

    private static final String ANSWER = """
            {"text":"Add hail protection to your car policy.",
             "rationale":"Hail claim approved on a car policy without the option."}
            """;

    @Inject
    StubChatModel model;

    private final List<LogRecord> records = new CopyOnWriteArrayList<>();
    private final Logger crmLogger = Logger.getLogger("org.acme.crm");
    private final Handler handler = new Handler() {
        @Override
        public void publish(LogRecord record) {
            records.add(record);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };

    @BeforeEach
    void setUp() {
        model.reset();
        crmLogger.addHandler(handler);
    }

    @AfterEach
    void tearDown() {
        crmLogger.removeHandler(handler);
    }

    @Test
    void ac1_offerStorageFailureIsNotLoggedAsAnInteractionFailureAndIsDeadLettered() {
        UUID claimId = UUID.randomUUID();
        answerWithClashingOffer(claimId);

        publish("claim-approved", approved(claimId), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertThat(
                deadLettersContaining("claim-approved-dlq", claimId.toString())).isNotEmpty());
        assertThat(errorTextsOf(claimId)).noneMatch(text -> text.contains("interaction"));
    }

    @Test
    void ac2_interactionStorageFailureNamesTheClaimAndIsDeadLettered() {
        UUID claimId = UUID.randomUUID();

        publish("claim-rejected", rejectedWithoutPolicyNumber(claimId), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertThat(
                deadLettersContaining("claim-rejected-dlq", claimId.toString())).isNotEmpty());
        assertThat(errorTextsOf(claimId)).isNotEmpty();
    }

    private List<String> errorTextsOf(UUID claimId) {
        return records.stream().filter(r -> r.getLevel().intValue() >= Level.SEVERE.intValue())
                .map(r -> new SimpleFormatter().formatMessage(r))
                .filter(text -> text.contains(claimId.toString())).toList();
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

    private static String approved(UUID claimId) {
        return """
                {"claimId":"%s","policyNumber":"CAR-2024-0042","customerId":"C-1001","amount":4800,"currency":"EUR",
                "approvedAt":"2026-12-01T10:15:30Z","incidentType":"HAIL","region":"FR-IDF"}"""
                .formatted(claimId);
    }

    /**
     * Without a policy number the interaction violates its not-null constraint, so storing it fails.
     */
    private static String rejectedWithoutPolicyNumber(UUID claimId) {
        return """
                {"claimId":"%s","customerId":"C-1002","rejectedAt":"2026-12-01T10:15:30Z"}"""
                .formatted(claimId);
    }

    private static String bootstrapServers() {
        return ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class);
    }

    private static void publish(String topic, String json, String outboxId) {
        Map<String, Object> config = Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers(),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(config)) {
            ProducerRecord<String, String> record = new ProducerRecord<>(topic, "test-key", json);
            record.headers().add("outbox-id", outboxId.getBytes(StandardCharsets.UTF_8));
            producer.send(record);
            producer.flush();
        }
    }

    private static List<String> deadLettersContaining(String topic, String text) {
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
