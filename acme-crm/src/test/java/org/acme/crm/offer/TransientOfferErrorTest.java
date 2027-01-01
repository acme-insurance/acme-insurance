package org.acme.crm.offer;

import dev.langchain4j.exception.RateLimitException;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.crm.InteractionEntity;
import org.acme.llm.StubChatModel;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Tests that an offer that fails with a transient model error is deferred, and that a final error is not.
 */
@QuarkusTest
class TransientOfferErrorTest {

    private static final String ANSWER = """
            {"text":"Add hail protection to your car policy.",
             "rationale":"Hail claim approved on a car policy without the option."}
            """;

    @Inject
    StubChatModel model;

    @Inject
    DeferredOfferRetry retry;

    @BeforeEach
    void resetModel() {
        model.reset();
    }

    @Test
    void ac1_rateLimitStoresOneInteractionAndOneDeferredOffer() {
        model.answerWith(() -> {
            throw new RateLimitException("rate limit");
        });
        UUID claimId = UUID.randomUUID();

        publish(claimId, UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(interactionsOf(claimId)).hasSize(1);
            assertThat(offersOf(claimId)).singleElement()
                    .satisfies(offer -> assertThat(offer.status).isEqualTo(HailOfferStatus.DEFERRED));
        });
        awaitAcknowledged();
        assertThat(interactionsOf(claimId)).hasSize(1);
        assertThat(offersOf(claimId)).hasSize(1);
    }

    @Test
    void ac2_retryJobWritesTheDeferredOfferOnce() {
        model.answerWith(() -> {
            throw new RateLimitException("rate limit");
        });
        UUID claimId = UUID.randomUUID();
        publish(claimId, UUID.randomUUID().toString());
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(offersOf(claimId)).hasSize(1));
        model.answerWith(() -> ANSWER);

        retry.run();
        retry.run();

        assertThat(offersOf(claimId)).singleElement().satisfies(offer -> {
            assertThat(offer.status).isEqualTo(HailOfferStatus.PROPOSED);
            assertThat(offer.text).isEqualTo("Add hail protection to your car policy.");
        });
        List<String> claims = given().queryParam("status", "PROPOSED").get("/offers").then().statusCode(200)
                .extract().jsonPath().getList("claimId");
        assertThat(claims).containsOnlyOnce(claimId.toString());
    }

    @Test
    void ac3_timeoutStoresNoOfferAndTheAgentIsCalledOnce() {
        AtomicInteger calls = new AtomicInteger();
        model.answerWith(() -> {
            calls.incrementAndGet();
            throw new dev.langchain4j.exception.TimeoutException("timeout");
        });
        UUID claimId = UUID.randomUUID();

        publish(claimId, UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(interactionsOf(claimId)).hasSize(1));
        awaitAcknowledged();
        assertThat(offersOf(claimId)).isEmpty();
        assertThat(calls).hasValue(1);
    }

    @Test
    void ac3_invalidAnswerStoresNoOfferAndTheAgentIsCalledTwice() {
        AtomicInteger calls = new AtomicInteger();
        model.answerWith(() -> {
            calls.incrementAndGet();
            return "not json";
        });
        UUID claimId = UUID.randomUUID();

        publish(claimId, UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(interactionsOf(claimId)).hasSize(1));
        awaitAcknowledged();
        assertThat(offersOf(claimId)).isEmpty();
        // Two calls come from the guardrail, not from CRM code: quarkus.langchain4j.guardrails.max-retries=2
        // counts model requests, so it is the first answer plus one guardrail re-prompt.
        assertThat(calls).hasValue(2);
    }

    @Test
    void ac4_redeliveryWithADeferredOfferStoresNoSecondOfferAndDoesNotCallTheAgent() {
        AtomicInteger calls = new AtomicInteger();
        model.answerWith(() -> {
            calls.incrementAndGet();
            throw new RateLimitException("rate limit");
        });
        UUID claimId = UUID.randomUUID();
        String outboxId = UUID.randomUUID().toString();
        publish(claimId, outboxId);
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(offersOf(claimId)).hasSize(1));

        publish(claimId, outboxId);
        awaitAcknowledged();

        assertThat(offersOf(claimId)).singleElement()
                .satisfies(offer -> assertThat(offer.status).isEqualTo(HailOfferStatus.DEFERRED));
        assertThat(calls).hasValue(1);
    }

    /**
     * A later message on the same partition is consumed after the one under test, so once its interaction exists
     * the earlier message was acknowledged or dead-lettered.
     */
    private void awaitAcknowledged() {
        UUID marker = UUID.randomUUID();
        publish(marker, UUID.randomUUID().toString(), "C-9101", "P-1");
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(interactionsOf(marker)).hasSize(1));
    }

    private static List<InteractionEntity> interactionsOf(UUID claimId) {
        return QuarkusTransaction.requiringNew().call(() -> InteractionEntity.listByClaimId(claimId));
    }

    private static List<HailOfferEntity> offersOf(UUID claimId) {
        return QuarkusTransaction.requiringNew().call(() -> HailOfferEntity.listByClaimId(claimId));
    }

    private static void publish(UUID claimId, String outboxId) {
        publish(claimId, outboxId, "C-1001", "CAR-2024-0042");
    }

    private static void publish(UUID claimId, String outboxId, String customerId, String policyNumber) {
        Map<String, Object> config = Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,
                ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(config)) {
            // One fixed key keeps all test messages on one partition, so they are consumed in order.
            ProducerRecord<String, String> record = new ProducerRecord<>("claim-approved", "test-key", """
                    {"claimId":"%s","policyNumber":"%s","customerId":"%s","amount":4800,
                    "currency":"EUR","approvedAt":"2026-12-01T10:15:30Z","incidentType":"HAIL","region":"FR-IDF"}"""
                    .formatted(claimId, policyNumber, customerId));
            record.headers().add("outbox-id", outboxId.getBytes(StandardCharsets.UTF_8));
            producer.send(record);
            producer.flush();
        }
    }
}
