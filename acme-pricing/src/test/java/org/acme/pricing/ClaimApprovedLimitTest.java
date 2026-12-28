package org.acme.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import org.acme.llm.StubChatModel;
import org.acme.pricing.risk.Risks;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.kafka.InjectKafkaCompanion;
import io.quarkus.test.kafka.KafkaCompanionResource;
import io.smallrye.reactive.messaging.kafka.companion.KafkaCompanion;
import jakarta.inject.Inject;

/**
 * Short model timeouts and a model that hangs on the first claim: the consumer goes on with the second one. The
 * profile is new because the existing ones keep the 30 s and 60 s timeouts, and a hang would last a minute.
 */
@QuarkusTest
@WithTestResource(KafkaCompanionResource.class)
@TestProfile(ClaimApprovedLimitTest.ShortTimeouts.class)
class ClaimApprovedLimitTest {

    public static class ShortTimeouts implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("acme.llm.timeout", "1s", "acme.llm.call-timeout", "2", "quarkus.fault-tolerance.global.timeout.value", "2",
                    "mp.messaging.incoming.claim-approved.throttled.unprocessed-record-max-age.ms", "6000");
        }
    }

    @InjectKafkaCompanion
    KafkaCompanion companion;

    @Inject
    StubChatModel model;

    @Inject
    Risks risks;

    @BeforeEach
    void resetModel() {
        model.reset();
    }

    @Test
    void ac3TheRiskOfTheSecondClaimIsStoredAfterTheModelHungOnTheFirst() {
        var hung = new java.util.concurrent.atomic.AtomicBoolean();
        model.answerWith(() -> {
            if (hung.compareAndSet(false, true)) {
                try {
                    new java.util.concurrent.CountDownLatch(1).await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("interrupted");
                }
            }
            return "{\"level\":\"LOW\",\"rationale\":\"fine\"}";
        });
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        publish("limit-1-" + first, first);
        publish("limit-2-" + second, second);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(risks.ofClaim(second)).hasSize(1));
    }

    private void publish(String outboxId, UUID claimId) {
        var record = new ProducerRecord<String, String>("claim-approved", "key", """
                {"claimId":"%s","policyNumber":"CAR-2024-0042","customerId":"CUST-1001","amount":4800.00,\
                "currency":"EUR","approvedAt":"2026-12-10T10:15:30Z","incidentType":"HAIL","region":"FR-69"}"""
                .formatted(claimId));
        record.headers().add("outbox-id", outboxId.getBytes(StandardCharsets.UTF_8));
        companion.produceStrings().fromRecords(record).awaitCompletion();
    }
}
