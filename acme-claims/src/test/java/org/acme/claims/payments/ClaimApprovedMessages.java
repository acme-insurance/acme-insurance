package org.acme.claims.payments;

import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.eclipse.microprofile.config.ConfigProvider;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

/**
 * Publishes {@code ClaimApproved} messages on the Kafka of the Dev Services, as the outbox relay does. Test helper.
 */
final class ClaimApprovedMessages {

    static final String TOPIC = "claim-approved";

    private ClaimApprovedMessages() {
    }

    /**
     * The JSON of Marie's approved claim: 4800.00 EUR.
     */
    static String marie(UUID claimId) {
        return """
                {"claimId":"%s","policyNumber":"CAR-2024-0042","customerId":"C-1001","amount":4800.00,
                "currency":"EUR","approvedAt":"2026-12-01T10:15:30Z"}""".formatted(claimId);
    }

    /**
     * Sends a message keyed by the claim id, with an {@code outbox-id} header, or without it when the id is null.
     */
    static void publish(UUID claimId, String json, String outboxId) {
        publish(claimId, json, outboxId, Map.of());
    }

    /**
     * Sends a message like {@link #publish(UUID, String, String)}, with more headers.
     */
    static void publish(UUID claimId, String json, String outboxId, Map<String, String> headers) {
        Map<String, Object> config = Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,
                ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(config)) {
            ProducerRecord<String, String> record = new ProducerRecord<>(TOPIC, claimId.toString(), json);
            if (outboxId != null) {
                record.headers().add("outbox-id", outboxId.getBytes(StandardCharsets.UTF_8));
            }
            headers.forEach((name, value) -> record.headers().add(name, value.getBytes(StandardCharsets.UTF_8)));
            producer.send(record);
            producer.flush();
        }
    }
}
