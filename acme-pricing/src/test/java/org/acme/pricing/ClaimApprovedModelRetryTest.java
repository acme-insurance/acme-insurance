package org.acme.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.acme.llm.StubChatModel;
import org.acme.pricing.risk.Risks;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.langchain4j.exception.RateLimitException;
import dev.langchain4j.exception.TimeoutException;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.kafka.InjectKafkaCompanion;
import io.quarkus.test.kafka.KafkaCompanionResource;
import io.smallrye.reactive.messaging.kafka.companion.ConsumerTask;
import io.smallrye.reactive.messaging.kafka.companion.KafkaCompanion;
import jakarta.inject.Inject;

/**
 * The consumer tries the risk agent again after a transient model error. The profile is new because it shortens the
 * pause between two attempts from 10 s to 100 ms; the other profiles keep the default.
 */
@QuarkusTest
@WithTestResource(KafkaCompanionResource.class)
@TestProfile(ClaimApprovedModelRetryTest.ShortPause.class)
class ClaimApprovedModelRetryTest {

    private static final String DEAD_LETTER_TOPIC = "claim-approved-dlq";
    private static final String RISK = "{\"level\":\"LOW\",\"rationale\":\"fine\"}";

    public static class ShortPause implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("acme.pricing.model-retry.max-attempts", "3", "acme.pricing.model-retry.delay", "100ms");
        }
    }

    @InjectKafkaCompanion
    KafkaCompanion companion;

    @Inject
    StubChatModel model;

    @Inject
    Risks risks;

    @Inject
    Losses losses;

    @Inject
    ModelRetryConfig retry;

    private ConsumerTask<String, String> deadLetters;

    @BeforeEach
    void resetModel() {
        model.reset();
        deadLetters = companion.consumeStrings().withProp("group.id", "test-dlq-" + UUID.randomUUID())
                .withProp("auto.offset.reset", "earliest").fromTopics(DEAD_LETTER_TOPIC);
    }

    @AfterEach
    void stopReading() {
        deadLetters.stop();
    }

    @Test
    void ac1ARateLimitOnceThenARiskStoresOneLossAndOneRiskAndNoDeadLetter() {
        AtomicInteger calls = new AtomicInteger();
        model.answerWith(request -> {
            if (calls.getAndIncrement() == 0) {
                throw new RateLimitException("slow down");
            }
            return RISK;
        });
        UUID claim = UUID.randomUUID();
        publish(claim);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(risks.ofClaim(claim)).hasSize(1));
        // A failed message would reach the dead-letter topic before a later one is stored: wait for a marker claim.
        UUID marker = UUID.randomUUID();
        publish(marker);
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(risks.ofClaim(marker)).hasSize(1));
        assertThat(losses.countByOutboxId("retry-" + claim)).isEqualTo(1);
        assertThat(deadLettered(claim)).isFalse();
    }

    @Test
    void ac2ARateLimitEveryTimeCallsTheModelMaxAttemptsTimesAndDeadLettersTheMessage() {
        model.answerWith(request -> {
            throw new RateLimitException("slow down");
        });
        UUID claim = UUID.randomUUID();
        publish(claim);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(deadLettered(claim)).isTrue());
        assertThat(model.requests()).hasSize(retry.maxAttempts());
        assertThat(losses.countByOutboxId("retry-" + claim)).isEqualTo(1);
        assertThat(risks.ofClaim(claim)).isEmpty();
    }

    @Test
    void ac3ATimeoutIsNotTriedAgainAndDeadLettersTheMessage() {
        model.answerWith(request -> {
            throw new TimeoutException("too slow");
        });
        UUID claim = UUID.randomUUID();
        publish(claim);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(deadLettered(claim)).isTrue());
        assertThat(model.requests()).hasSize(1);
    }

    @Test
    void ac3AnInvalidAnswerIsNotTriedAgainBeyondTheGuardrailAndDeadLettersTheMessage() {
        model.answerWith(request -> "not json");
        UUID claim = UUID.randomUUID();
        publish(claim);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(deadLettered(claim)).isTrue());
        // The guardrail asks the model once more (max-retries 2); the consumer does not call the agent again.
        assertThat(model.requests()).hasSize(2);
    }

    private boolean deadLettered(UUID claim) {
        return deadLetters.getRecords().stream().anyMatch(r -> r.value().contains(claim.toString()));
    }

    private void publish(UUID claim) {
        var record = new ProducerRecord<String, String>("claim-approved", "key", """
                {"claimId":"%s","policyNumber":"CAR-2024-0042","customerId":"CUST-1001","amount":4800.00,\
                "currency":"EUR","approvedAt":"2026-12-10T10:15:30Z","incidentType":"HAIL","region":"FR-69"}"""
                .formatted(claim));
        record.headers().add("outbox-id", ("retry-" + claim).getBytes(StandardCharsets.UTF_8));
        companion.produceStrings().fromRecords(record).awaitCompletion();
    }
}
