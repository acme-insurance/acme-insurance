package org.acme.crm.offer;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.crm.InteractionEntity;
import org.acme.llm.StubChatModel;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Tests the offer of an approved hail claim end to end, from the message to the offer and the audit entry, with a
 * stub chat model.
 */
@QuarkusTest
class HailOfferAgentCallTest {

    private static final String ANSWER = """
            {"text":"Add hail protection to your car policy.",
             "rationale":"Hail claim approved on a car policy without the option."}
            """;

    private static final String BLANK_TEXT = """
            {"text":"  ","rationale":"Hail claim approved on a car policy without the option."}
            """;

    @Inject
    StubChatModel model;

    @Inject
    AuditLog auditLog;

    @Inject
    ObjectMapper mapper;

    @BeforeEach
    void resetModel() {
        model.reset();
    }

    @Test
    void ac1_aConsumedClaimStoresAnOfferAndOneEntryWithInputAnswerAndTokens() {
        model.answerWith(() -> ANSWER);
        model.reportTokens(120, 30);
        UUID claimId = UUID.randomUUID();

        publish(claimId);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(offersOf(claimId)).hasSize(1));
        List<AuditEntry> entries = auditLog.entriesOf(claimId.toString());
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().action()).isEqualTo("agent-call");
        assertThat(entries.getFirst().actor()).isEqualTo("OfferAgent");
        JsonNode details = mapper.readTree(entries.getFirst().details());
        assertThat(details.get("input").get("productType").asString()).isEqualTo("CAR");
        assertThat(details.get("output").get("text").asString()).isEqualTo("Add hail protection to your car policy.");
        assertThat(details.get("tokenUsage").get("inputTokens").asInt()).isEqualTo(120);
        assertThat(details.get("tokenUsage").get("outputTokens").asInt()).isEqualTo(30);
    }

    @Test
    void ac2_aBlankTextIsAskedAgainAndTheValidOfferIsStored() {
        model.answerWith(request -> model.requests().size() == 1 ? BLANK_TEXT : ANSWER);
        UUID claimId = UUID.randomUUID();

        publish(claimId);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(offersOf(claimId)).hasSize(1));
        assertThat(offersOf(claimId).getFirst().text).isEqualTo("Add hail protection to your car policy.");
        assertThat(model.requests()).hasSize(2);
    }

    @Test
    void ac3_aModelThatNeverGivesAValidOfferStoresTheInteractionNoOfferAndTheFailure() {
        model.answerWith(() -> BLANK_TEXT);
        UUID claimId = UUID.randomUUID();

        publish(claimId);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(interactionsOf(claimId)).hasSize(1);
            List<AuditEntry> entries = auditLog.entriesOf(claimId.toString());
            assertThat(entries).hasSize(1);
            JsonNode output = mapper.readTree(entries.getFirst().details()).get("output");
            assertThat(output.has("failed")).isTrue();
        });
        assertThat(offersOf(claimId)).isEmpty();
    }

    @Test
    void ac2_aMessageWithoutTheHeadersGivesAnEntryWithoutPerson() {
        model.answerWith(() -> ANSWER);
        UUID claimId = UUID.randomUUID();

        publish(claimId);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(offersOf(claimId)).hasSize(1));
        assertThat(auditLog.entriesOf(claimId.toString()).getFirst().onBehalfOf()).isNull();
    }

    @Test
    void ac3_withSecurityOffTheHeadersAreIgnored() {
        model.answerWith(() -> ANSWER);
        UUID claimId = UUID.randomUUID();

        publish(claimId, Map.of("acme-on-behalf-of", "dupont", "acme-workload", "acme-claims"));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(offersOf(claimId)).hasSize(1));
        assertThat(auditLog.entriesOf(claimId.toString()).getFirst().onBehalfOf()).isNull();
    }

    private static List<InteractionEntity> interactionsOf(UUID claimId) {
        return QuarkusTransaction.requiringNew().call(() -> InteractionEntity.listByClaimId(claimId));
    }

    static List<HailOfferEntity> offersOf(UUID claimId) {
        return QuarkusTransaction.requiringNew().call(() -> HailOfferEntity.listByClaimId(claimId));
    }

    private static void publish(UUID claimId) {
        publish(claimId, Map.of());
    }

    static void publish(UUID claimId, Map<String, String> headers) {
        String json = """
                {"claimId":"%s","policyNumber":"CAR-2024-0042","customerId":"C-1001","amount":4800,"currency":"EUR",
                "approvedAt":"2026-12-01T10:15:30Z","incidentType":"HAIL","region":"FR-IDF"}""".formatted(claimId);
        Map<String, Object> config = Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,
                ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(config)) {
            ProducerRecord<String, String> record = new ProducerRecord<>("claim-approved", "test-key", json);
            record.headers().add("outbox-id", UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8));
            headers.forEach((name, value) -> record.headers().add(name, value.getBytes(StandardCharsets.UTF_8)));
            producer.send(record);
            producer.flush();
        }
    }
}
