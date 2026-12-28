package org.acme.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.acme.api.claims.ClaimApproved;
import org.acme.api.claims.IncidentType;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import io.smallrye.reactive.messaging.kafka.api.IncomingKafkaRecordMetadata;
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
            IncomingKafkaRecordMetadata<String, String> kafka = metadata(outboxId);
            ClaimApproved event = claim(UUID.randomUUID());
            CyclicBarrier start = new CyclicBarrier(DELIVERIES);
            List<Future<?>> results = new ArrayList<>();
            try (ExecutorService pool = Executors.newFixedThreadPool(DELIVERIES)) {
                for (int i = 0; i < DELIVERIES; i++) {
                    results.add(pool.submit(() -> {
                        start.await();
                        consumer.consume(event, kafka);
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
        IncomingKafkaRecordMetadata<String, String> kafka = metadata("outbox-again");
        ClaimApproved event = claim(UUID.randomUUID());
        consumer.consume(event, kafka);
        consumer.consume(event, kafka);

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
    void ac4FailsAnUnreadableMessage() {
        assertThatThrownBy(() -> consumer.consume(null, metadata("outbox-invalid")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(losses.countByOutboxId("outbox-invalid")).isZero();
    }

    private static IncomingKafkaRecordMetadata<String, String> metadata(String outboxId) {
        var record = new ConsumerRecord<>("claim-approved", 0, 0L, "key", "{}");
        record.headers().add("outbox-id", outboxId.getBytes(StandardCharsets.UTF_8));
        return new IncomingKafkaRecordMetadata<>(record, "claim-approved");
    }

    private static ClaimApproved claim(UUID claimId) {
        return new ClaimApproved(claimId, "CAR-2024-0042", "CUST-1001", new BigDecimal("4800.00"), "EUR",
                Instant.parse("2026-12-10T10:15:30Z"), IncidentType.HAIL, "FR-69");
    }
}
