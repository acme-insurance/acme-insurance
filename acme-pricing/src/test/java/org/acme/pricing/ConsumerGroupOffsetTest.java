package org.acme.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.kafka.InjectKafkaCompanion;
import io.quarkus.test.kafka.KafkaCompanionResource;
import io.smallrye.reactive.messaging.kafka.companion.KafkaCompanion;

@QuarkusTest
@WithTestResource(KafkaCompanionResource.class)
class ConsumerGroupOffsetTest {

    @InjectKafkaCompanion
    KafkaCompanion companion;

    @Test
    void ac2_groupAcmePricingCommitsAnOffsetOnTheApprovedTopic() {
        String outboxId = "outbox-offset-" + UUID.randomUUID();
        publish(outboxId, """
                {"claimId":"%s","policyNumber":"CAR-2024-0042","customerId":"CUST-1001","amount":4800.00,\
                "currency":"EUR","approvedAt":"2026-12-10T10:15:30Z","incidentType":"HAIL","region":"FR-69"}"""
                .formatted(UUID.randomUUID()));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            Map<TopicPartition, OffsetAndMetadata> committed = companion.consumerGroups().offsets("acme-pricing");
            assertThat(committed).anySatisfy((tp, offset) -> {
                assertThat(tp.topic()).isEqualTo("claim-approved");
                assertThat(offset.offset()).isPositive();
            });
        });
    }

    private void publish(String outboxId, String json) {
        var record = new ProducerRecord<String, String>("claim-approved", "key", json);
        record.headers().add("outbox-id", outboxId.getBytes(StandardCharsets.UTF_8));
        companion.produceStrings().fromRecords(record).awaitCompletion();
    }
}
