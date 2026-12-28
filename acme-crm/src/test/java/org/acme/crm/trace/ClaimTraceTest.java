package org.acme.crm.trace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.acme.llm.StubChatModel;
import org.acme.crm.offer.HailOfferEntity;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;

/**
 * The trace of a claim reaches the offer agent of CRM, and the span of the agent call holds no text (ADR 0016).
 */
@QuarkusTest
class ClaimTraceTest {

    private static final AttributeKey<String> OPERATION = AttributeKey.stringKey("gen_ai.operation.name");
    private static final AttributeKey<String> DESTINATION = AttributeKey.stringKey("messaging.destination.name");
    private static final AttributeKey<String> REQUEST_MODEL = AttributeKey.stringKey("gen_ai.request.model");
    private static final AttributeKey<Long> INPUT_TOKENS = AttributeKey.longKey("gen_ai.usage.input_tokens");
    private static final AttributeKey<Long> OUTPUT_TOKENS = AttributeKey.longKey("gen_ai.usage.output_tokens");
    private static final String ANSWER_TEXT = "Add hail protection to your car policy.";

    @Inject
    InMemorySpanExporter spans;

    @Inject
    StubChatModel model;

    @BeforeEach
    void reset() {
        model.reset();
        spans.reset();
        model.requestedModel("gpt-4o-mini");
        model.reportTokens(120, 30);
        model.answerWith(() -> "{\"text\":\"" + ANSWER_TEXT + "\",\"rationale\":\"Hail claim approved.\"}");
    }

    @AfterEach
    void clean() {
        model.reset();
        spans.reset();
    }

    @Test
    void ac2AndAc3TheAgentCallSpanHasTheTraceIdOfTheMessageTheModelTheTokensAndNoText() {
        UUID claimId = UUID.randomUUID();
        String traceId = "4bf92f3577b34da6a3ce929d0e0e4736";

        publish(claimId, traceId);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(offersOf(claimId)).hasSize(1);
            assertThat(chatSpans()).extracting(SpanData::getTraceId).contains(traceId);
        });
        SpanData span = chatSpans().stream().filter(s -> traceId.equals(s.getTraceId())).findFirst().orElseThrow();
        assertThat(span.getAttributes().get(REQUEST_MODEL)).isNotBlank();
        assertThat(span.getAttributes().get(INPUT_TOKENS)).isEqualTo(120L);
        assertThat(span.getAttributes().get(OUTPUT_TOKENS)).isEqualTo(30L);
        String everything = span.getAttributes().toString() + span.getEvents();
        assertThat(everything).doesNotContain("hail protection").doesNotContain("FR-IDF");
    }

    private List<SpanData> consumerSpans() {
        return spans.getFinishedSpanItems().stream().filter(span -> span.getKind() == SpanKind.CONSUMER)
                .filter(span -> "claim-approved".equals(span.getAttributes().get(DESTINATION))).toList();
    }

    @Test
    void ac2TheConsumerSpanHasTheTraceIdOfTheMessage() {
        UUID claimId = UUID.randomUUID();
        String traceId = "4bf92f3577b34da6a3ce929d0e0e4736";

        publish(claimId, traceId);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(offersOf(claimId)).hasSize(1);
            assertThat(consumerSpans()).extracting(SpanData::getTraceId).contains(traceId);
        });
    }

    private List<SpanData> chatSpans() {
        return spans.getFinishedSpanItems().stream().filter(span -> "chat".equals(span.getAttributes().get(OPERATION)))
                .toList();
    }

    private static List<HailOfferEntity> offersOf(UUID claimId) {
        return QuarkusTransaction.requiringNew().call(() -> HailOfferEntity.listByClaimId(claimId));
    }

    private static void publish(UUID claimId, String traceId) {
        String json = """
                {"claimId":"%s","policyNumber":"CAR-2024-0042","customerId":"C-1001","amount":4800,"currency":"EUR",
                "approvedAt":"2026-12-01T10:15:30Z","incidentType":"HAIL","region":"FR-IDF"}""".formatted(claimId);
        var config = java.util.Map.<String, Object>of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,
                ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(config)) {
            ProducerRecord<String, String> record = new ProducerRecord<>("claim-approved", "test-key", json);
            record.headers().add("outbox-id", UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8));
            record.headers().add("traceparent",
                    ("00-" + traceId + "-00f067aa0ba902b7-01").getBytes(StandardCharsets.UTF_8));
            producer.send(record);
            producer.flush();
        }
    }
}
