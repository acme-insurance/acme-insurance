package org.acme.crm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringSerializer;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class ConsumerGroupOffsetTest {

    private static final String GROUP = "acme-crm";

    @Test
    void ac1_groupAcmeCrmCommitsOffsetsOnTheApprovedAndRejectedTopics() {
        String approvedCustomer = "C-" + UUID.randomUUID();
        String rejectedCustomer = "C-" + UUID.randomUUID();
        publish("claim-approved", """
                {"claimId":"%s","policyNumber":"P-1","customerId":"%s","amount":4800,"currency":"EUR",
                "approvedAt":"2026-12-01T10:15:30Z"}""".formatted(UUID.randomUUID(), approvedCustomer));
        publish("claim-rejected", """
                {"claimId":"%s","policyNumber":"P-1","customerId":"%s","rejectedAt":"2026-12-01T10:15:30Z"}"""
                .formatted(UUID.randomUUID(), rejectedCustomer));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(QuarkusTransaction.requiringNew().call(() -> InteractionEntity.listByCustomerId(approvedCustomer)))
                    .hasSize(1);
            assertThat(QuarkusTransaction.requiringNew().call(() -> InteractionEntity.listByCustomerId(rejectedCustomer)))
                    .hasSize(1);
            Map<TopicPartition, OffsetAndMetadata> committed = committedOffsets();
            assertThat(committed).anySatisfy((tp, offset) -> {
                assertThat(tp.topic()).isEqualTo("claim-approved");
                assertThat(offset.offset()).isPositive();
            });
            assertThat(committed).anySatisfy((tp, offset) -> {
                assertThat(tp.topic()).isEqualTo("claim-rejected");
                assertThat(offset.offset()).isPositive();
            });
        });
    }

    private static Map<TopicPartition, OffsetAndMetadata> committedOffsets() throws Exception {
        try (Admin admin = Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers()))) {
            return admin.listConsumerGroupOffsets(GROUP).partitionsToOffsetAndMetadata().get();
        }
    }

    private static String bootstrapServers() {
        return ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class);
    }

    private static void publish(String topic, String json) {
        Map<String, Object> config = Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers(),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(config)) {
            ProducerRecord<String, String> record = new ProducerRecord<>(topic, "test-key", json);
            record.headers().add("outbox-id", UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8));
            producer.send(record);
            producer.flush();
        }
    }
}
