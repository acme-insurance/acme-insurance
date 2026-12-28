package org.acme.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.acme.api.claims.IncidentType;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.kafka.InjectKafkaCompanion;
import io.quarkus.test.kafka.KafkaCompanionResource;
import io.smallrye.reactive.messaging.kafka.companion.KafkaCompanion;
import jakarta.inject.Inject;

@QuarkusTest
@WithTestResource(KafkaCompanionResource.class)
class ClaimApprovedConsumerTest {

    private static final String TOPIC = "claim-approved";
    private static final String DEAD_LETTER_TOPIC = "claim-approved-dlq";

    @InjectKafkaCompanion
    KafkaCompanion companion;

    @Inject
    Losses losses;

    @BeforeEach
    void clean() {
        losses.clear();
    }

    @Test
    void storesTheLossOfMariesClaim() {
        UUID claimId = UUID.randomUUID();
        publish("outbox-1", claimJson(claimId));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            List<LossEntity> stored = losses.all();
            assertThat(stored).hasSize(1);
            LossEntity loss = stored.get(0);
            assertThat(loss.claimId).isEqualTo(claimId);
            assertThat(loss.policyNumber).isEqualTo("CAR-2024-0042");
            assertThat(loss.customerId).isEqualTo("CUST-1001");
            assertThat(loss.amount).isEqualByComparingTo(new BigDecimal("4800.00"));
            assertThat(loss.currency).isEqualTo("EUR");
            assertThat(loss.approvedAt).isEqualTo(Instant.parse("2026-12-10T10:15:30Z"));
            assertThat(loss.outboxId).isEqualTo("outbox-1");
            assertThat(loss.incidentType).isEqualTo(IncidentType.HAIL);
            assertThat(loss.region).isEqualTo("FR-69");
        });
    }

    @Test
    void storesOneLossWhenTheSameMessageIsDeliveredTwice() {
        String json = claimJson(UUID.randomUUID());
        publish("outbox-twice", json);
        publish("outbox-twice", json);
        // A marker message shows that both copies were consumed: the topic is read in order.
        publish("outbox-marker", claimJson(UUID.randomUUID()));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(
                () -> assertThat(losses.hasOutboxId("outbox-marker")).isTrue());
        assertThat(losses.countByOutboxId("outbox-twice")).isEqualTo(1);
        assertThat(losses.all()).hasSize(2);
    }

    @Test
    void sendsAnInvalidMessageToTheDeadLetterTopicAndStoresTheNextOne() {
        publish("outbox-bad", "{\"claimId\":\"not-a-uuid\"}");
        publish("outbox-good", claimJson(UUID.randomUUID()));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(
                () -> assertThat(losses.hasOutboxId("outbox-good")).isTrue());
        assertThat(losses.hasOutboxId("outbox-bad")).isFalse();
        assertDeadLettered("{\"claimId\":\"not-a-uuid\"}");
    }

    @Test
    void sendsAMessageWithoutOutboxIdToTheDeadLetterTopicAndStoresTheNextOne() {
        UUID badClaim = UUID.randomUUID();
        String badJson = claimJson(badClaim);
        publishWithoutHeader(badJson);
        publish("outbox-after-no-header", claimJson(UUID.randomUUID()));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(
                () -> assertThat(losses.hasOutboxId("outbox-after-no-header")).isTrue());
        assertThat(losses.all()).extracting(l -> l.claimId).doesNotContain(badClaim);
        assertDeadLettered(badJson);
    }

    @Test
    void sendsAMessageWithoutAmountToTheDeadLetterTopicAndStoresTheNextOne() {
        UUID badClaim = UUID.randomUUID();
        String badJson = """
                {"claimId":"%s","policyNumber":"CAR-2024-0042","customerId":"CUST-1001",\
                "currency":"EUR","approvedAt":"2026-12-10T10:15:30Z","incidentType":"HAIL","region":"FR-69"}""".formatted(badClaim);
        publish("outbox-no-amount", badJson);
        publish("outbox-after-no-amount", claimJson(UUID.randomUUID()));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(
                () -> assertThat(losses.hasOutboxId("outbox-after-no-amount")).isTrue());
        assertThat(losses.hasOutboxId("outbox-no-amount")).isFalse();
        assertThat(losses.all()).extracting(l -> l.claimId).doesNotContain(badClaim);
        assertDeadLetteredWithClaim(badClaim);
    }

    @Test
    void sendsAMessageWithoutRegionToTheDeadLetterTopicAndStoresTheNextOne() {
        UUID badClaim = UUID.randomUUID();
        String badJson = claimJson(badClaim).replace(",\"region\":\"FR-69\"", "");
        publish("outbox-no-region", badJson);
        publish("outbox-after-no-region", claimJson(UUID.randomUUID()));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(
                () -> assertThat(losses.hasOutboxId("outbox-after-no-region")).isTrue());
        assertThat(losses.hasOutboxId("outbox-no-region")).isFalse();
        assertDeadLetteredWithClaim(badClaim);
    }

    private void assertDeadLetteredWithClaim(UUID claimId) {
        var task = companion.consumeStrings().withProp("group.id", "test-dlq-" + UUID.randomUUID())
                .withProp("auto.offset.reset", "earliest").fromTopics(DEAD_LETTER_TOPIC);
        try {
            await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(task.getRecords())
                    .extracting(r -> r.value()).anyMatch(v -> v.contains(claimId.toString())));
        } finally {
            task.stop();
        }
    }

    private void assertDeadLettered(String json) {
        var task = companion.consumeStrings().withProp("group.id", "test-dlq-" + UUID.randomUUID())
                .withProp("auto.offset.reset", "earliest").fromTopics(DEAD_LETTER_TOPIC);
        try {
            await().atMost(Duration.ofSeconds(30)).untilAsserted(
                    () -> assertThat(task.getRecords()).extracting(r -> r.value()).contains(json));
        } finally {
            task.stop();
        }
    }

    private void publishWithoutHeader(String json) {
        var record = new ProducerRecord<String, String>(TOPIC, "key", json);
        companion.produceStrings().fromRecords(record).awaitCompletion();
    }

    private void publish(String outboxId, String json) {
        var record = new ProducerRecord<String, String>(TOPIC, "key", json);
        record.headers().add("outbox-id", outboxId.getBytes(StandardCharsets.UTF_8));
        companion.produceStrings().fromRecords(record).awaitCompletion();
    }

    private static String claimJson(UUID claimId) {
        return """
                {"claimId":"%s","policyNumber":"CAR-2024-0042","customerId":"CUST-1001","amount":4800.00,\
                "currency":"EUR","approvedAt":"2026-12-10T10:15:30Z","incidentType":"HAIL","region":"FR-69"}""".formatted(claimId);
    }
}
