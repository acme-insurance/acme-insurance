package org.acme.crm.offer;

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Tests that an approved hail claim stores a proposed offer, with a stub chat model and the real database.
 */
@QuarkusTest
class HailOfferConsumerTest {

    private static final String ANSWER = """
            {"text":"Add hail protection to your car policy.",
             "rationale":"Hail claim approved on a car policy without the option."}
            """;

    @Inject
    StubChatModel model;

    @BeforeEach
    void resetModel() {
        model.reset();
        model.answerWith(() -> ANSWER);
    }

    @Test
    void ac1_approvedHailClaimOfMarieStoresAProposedOffer() {
        UUID claimId = UUID.randomUUID();

        publish("claim-approved", approved(claimId, "C-1001", "CAR-2024-0042", "\"HAIL\""));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            List<HailOfferEntity> offers = offersOf(claimId);
            assertThat(offers).hasSize(1);
            HailOfferEntity offer = offers.getFirst();
            assertThat(offer.customerId).isEqualTo("C-1001");
            assertThat(offer.policyNumber).isEqualTo("CAR-2024-0042");
            assertThat(offer.status).isEqualTo(HailOfferStatus.PROPOSED);
            assertThat(offer.text).isEqualTo("Add hail protection to your car policy.");
            assertThat(offer.rationale).isNotBlank();
        });
    }

    @Test
    void ac2_policyThatAlreadyHasTheOptionGetsNoOfferAndTheModelIsNotCalled() {
        UUID claimId = UUID.randomUUID();
        UUID marker = UUID.randomUUID();

        publish("claim-approved", approved(claimId, "C-1002", "CAR-2025-0310", "\"HAIL\""));
        publish("claim-approved", approved(marker, "C-9001", "P-1", "null"));

        awaitInteraction("C-9001");
        assertThat(offersOf(claimId)).isEmpty();
        assertThat(interactionsOf("C-1002")).isNotEmpty();
        assertThat(model.requests()).isEmpty();
    }

    @Test
    void ac3_claimWithoutIncidentTypeGetsNoOfferAndTheModelIsNotCalled() {
        UUID claimId = UUID.randomUUID();
        UUID marker = UUID.randomUUID();

        publish("claim-approved", approved(claimId, "C-1001", "CAR-2024-0042", "null"));
        publish("claim-approved", approved(marker, "C-9002", "P-1", "null"));

        awaitInteraction("C-9002");
        assertThat(offersOf(claimId)).isEmpty();
        assertThat(model.requests()).isEmpty();
    }

    @Test
    void ac3_rejectedClaimGetsNoOfferAndTheModelIsNotCalled() {
        UUID claimId = UUID.randomUUID();
        UUID marker = UUID.randomUUID();

        publish("claim-rejected", rejected(claimId, "C-1001", "CAR-2024-0042"));
        publish("claim-rejected", rejected(marker, "C-9003", "P-1"));

        awaitInteraction("C-9003");
        assertThat(offersOf(claimId)).isEmpty();
        assertThat(model.requests()).isEmpty();
    }

    @Test
    void ac4_sameMessageDeliveredTwiceStoresOneOffer() {
        UUID claimId = UUID.randomUUID();
        UUID marker = UUID.randomUUID();
        String outboxId = UUID.randomUUID().toString();
        String message = approved(claimId, "C-1001", "CAR-2024-0042", "\"HAIL\"");

        publish("claim-approved", message, outboxId);
        publish("claim-approved", message, outboxId);
        publish("claim-approved", approved(marker, "C-9004", "P-1", "null"));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(offersOf(claimId)).hasSize(1));
        awaitInteraction("C-9004");
        assertThat(offersOf(claimId)).hasSize(1);
    }

    @Test
    void ac2_anOfferTextOf4001CharactersThenAValidOfferStoresTheSecondOfferAfterTwoRequests() {
        assertLongAnswerIsAskedAgain(offerAnswer(4001, 10));
    }

    @Test
    void ac2_anOfferRationaleOf4001CharactersThenAValidOfferStoresTheSecondOfferAfterTwoRequests() {
        assertLongAnswerIsAskedAgain(offerAnswer(10, 4001));
    }

    @Test
    void ac3_anOfferTextAndRationaleOfExactly4000CharactersAreStoredAfterOneRequest() {
        model.answerWith(() -> offerAnswer(4000, 4000));
        UUID claimId = UUID.randomUUID();

        publish("claim-approved", approved(claimId, "C-1001", "CAR-2024-0042", "\"HAIL\""));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(offersOf(claimId)).hasSize(1));
        assertThat(model.requests()).hasSize(1);
        assertThat(offersOf(claimId).getFirst().text).hasSize(4000);
        assertThat(offersOf(claimId).getFirst().rationale).hasSize(4000);
    }

    private void assertLongAnswerIsAskedAgain(String tooLong) {
        AtomicInteger calls = new AtomicInteger();
        model.answerWith(() -> calls.getAndIncrement() == 0 ? tooLong : ANSWER);
        UUID claimId = UUID.randomUUID();

        publish("claim-approved", approved(claimId, "C-1001", "CAR-2024-0042", "\"HAIL\""));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(offersOf(claimId)).hasSize(1));
        assertThat(model.requests()).hasSize(2);
        assertThat(offersOf(claimId).getFirst().text).isEqualTo("Add hail protection to your car policy.");
    }

    private static String offerAnswer(int textLength, int rationaleLength) {
        return "{\"text\":\"" + "a".repeat(textLength) + "\",\"rationale\":\"" + "b".repeat(rationaleLength) + "\"}";
    }

    private static void awaitInteraction(String customerId) {
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(interactionsOf(customerId)).hasSize(1));
    }

    private static List<InteractionEntity> interactionsOf(String customerId) {
        return QuarkusTransaction.requiringNew().call(() -> InteractionEntity.listByCustomerId(customerId));
    }

    private static List<HailOfferEntity> offersOf(UUID claimId) {
        return QuarkusTransaction.requiringNew().call(() -> HailOfferEntity.listByClaimId(claimId));
    }

    private static String approved(UUID claimId, String customerId, String policyNumber, String incidentType) {
        return """
                {"claimId":"%s","policyNumber":"%s","customerId":"%s","amount":4800,"currency":"EUR",
                "approvedAt":"2026-12-01T10:15:30Z","incidentType":%s,"region":"FR-IDF"}"""
                .formatted(claimId, policyNumber, customerId, incidentType);
    }

    private static String rejected(UUID claimId, String customerId, String policyNumber) {
        return """
                {"claimId":"%s","policyNumber":"%s","customerId":"%s","rejectedAt":"2026-12-01T10:15:30Z"}"""
                .formatted(claimId, policyNumber, customerId);
    }

    private static void publish(String topic, String json) {
        publish(topic, json, UUID.randomUUID().toString());
    }

    private static void publish(String topic, String json, String outboxId) {
        Map<String, Object> config = Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,
                ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(config)) {
            // One fixed key keeps all test messages of a topic on one partition, so they are consumed in order.
            ProducerRecord<String, String> record = new ProducerRecord<>(topic, "test-key", json);
            record.headers().add("outbox-id", outboxId.getBytes(StandardCharsets.UTF_8));
            producer.send(record);
            producer.flush();
        }
    }
}
