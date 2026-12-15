package org.acme.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.kafka.KafkaCompanionResource;
import jakarta.inject.Inject;

/**
 * Calls the consumer directly, so that two deliveries of one message run at the same time. A call that throws is a
 * message the connector sends to {@code claim-approved-dlq}.
 */
@QuarkusTest
@WithTestResource(KafkaCompanionResource.class)
class ClaimApprovedConsumerDuplicateTest {

    private static final int DELIVERIES = 8;

    @Inject
    ClaimApprovedConsumer consumer;

    @Inject
    Losses losses;

    @BeforeEach
    void clean() {
        losses.clear();
    }

    @Test
    void ac1StoresOneLossWhenTwoDeliveriesRunAtTheSameTime() throws Exception {
        for (int round = 0; round < 5; round++) {
            String outboxId = "outbox-race-" + round;
            ConsumerRecord<String, String> record = record(outboxId, claimJson(UUID.randomUUID()));
            CyclicBarrier start = new CyclicBarrier(DELIVERIES);
            List<Future<?>> results = new ArrayList<>();
            try (ExecutorService pool = Executors.newFixedThreadPool(DELIVERIES)) {
                for (int i = 0; i < DELIVERIES; i++) {
                    results.add(pool.submit(() -> {
                        start.await();
                        consumer.consume(record);
                        return null;
                    }));
                }
                for (Future<?> result : results) {
                    result.get(); // throws if a delivery failed
                }
            }
            assertThat(losses.countByOutboxId(outboxId)).isEqualTo(1);
        }
    }

    @Test
    void ac2SkipsAMessageAlreadyStored() {
        ConsumerRecord<String, String> record = record("outbox-again", claimJson(UUID.randomUUID()));
        consumer.consume(record);
        consumer.consume(record);

        assertThat(losses.countByOutboxId("outbox-again")).isEqualTo(1);
    }

    @Test
    void ac3SkipsAnInsertRejectedByTheUniqueConstraint() {
        // No pre-check can help here: the insert goes straight at a row that already holds the outbox-id.
        assertThat(losses.insertIfAbsent("outbox-conflict", UUID.randomUUID())).isTrue();
        assertThat(losses.insertIfAbsent("outbox-conflict", UUID.randomUUID())).isFalse();

        assertThat(losses.countByOutboxId("outbox-conflict")).isEqualTo(1);
    }

    @Test
    void ac4FailsAnInvalidMessage() {
        assertThatThrownBy(() -> consumer.consume(record("outbox-invalid", "{\"claimId\":\"not-a-uuid\"}")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(losses.countByOutboxId("outbox-invalid")).isZero();
    }

    private static ConsumerRecord<String, String> record(String outboxId, String json) {
        var record = new ConsumerRecord<>("claim-approved", 0, 0L, "key", json);
        record.headers().add("outbox-id", outboxId.getBytes(StandardCharsets.UTF_8));
        return record;
    }

    private static String claimJson(UUID claimId) {
        return """
                {"claimId":"%s","policyNumber":"CAR-2024-0042","customerId":"CUST-1001","amount":4800.00,\
                "currency":"EUR","approvedAt":"2026-12-10T10:15:30Z",\
                "incidentType":"HAIL","region":"FR-69"}""".formatted(claimId);
    }
}
