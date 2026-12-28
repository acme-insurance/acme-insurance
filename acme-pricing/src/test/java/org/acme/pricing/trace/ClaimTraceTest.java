package org.acme.pricing.trace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.acme.api.claims.IncidentType;
import org.acme.llm.StubChatModel;
import org.acme.pricing.risk.RiskAgent;
import org.acme.pricing.risk.RiskFacts;
import org.acme.pricing.risk.Risks;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.kafka.InjectKafkaCompanion;
import io.quarkus.test.kafka.KafkaCompanionResource;
import io.smallrye.reactive.messaging.kafka.companion.KafkaCompanion;
import jakarta.inject.Inject;

/**
 * The trace of a claim reaches the risk agent of Pricing, and the span of the agent call holds no text (ADR 0016).
 */
@QuarkusTest
@WithTestResource(KafkaCompanionResource.class)
class ClaimTraceTest {

    private static final AttributeKey<String> OPERATION = AttributeKey.stringKey("gen_ai.operation.name");
    private static final AttributeKey<String> DESTINATION = AttributeKey.stringKey("messaging.destination.name");
    private static final AttributeKey<String> REQUEST_MODEL = AttributeKey.stringKey("gen_ai.request.model");
    private static final AttributeKey<Long> INPUT_TOKENS = AttributeKey.longKey("gen_ai.usage.input_tokens");
    private static final AttributeKey<Long> OUTPUT_TOKENS = AttributeKey.longKey("gen_ai.usage.output_tokens");

    @InjectKafkaCompanion
    KafkaCompanion companion;

    @Inject
    InMemorySpanExporter spans;

    @Inject
    StubChatModel model;

    @Inject
    RiskAgent agent;

    @Inject
    Risks risks;

    @BeforeEach
    @AfterEach
    void reset() {
        model.reset();
        spans.reset();
    }

    private List<SpanData> consumerSpans() {
        return spans.getFinishedSpanItems().stream().filter(span -> span.getKind() == SpanKind.CONSUMER)
                .filter(span -> "claim-approved".equals(span.getAttributes().get(DESTINATION))).toList();
    }

    private List<SpanData> chatSpans() {
        return spans.getFinishedSpanItems().stream().filter(span -> "chat".equals(span.getAttributes().get(OPERATION)))
                .toList();
    }

    private void sendTracedClaimApproved(UUID claimId, String traceId) {
        ProducerRecord<String, String> record = new ProducerRecord<>("claim-approved", claimId.toString(), """
                {"claimId":"%s","policyNumber":"CAR-2024-0042","customerId":"CUST-1001","amount":4800.00,
                "currency":"EUR","approvedAt":"2026-12-10T10:15:30Z","incidentType":"HAIL","region":"FR-69"}"""
                .formatted(claimId));
        record.headers().add("outbox-id", UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8));
        record.headers().add("traceparent",
                ("00-" + traceId + "-00f067aa0ba902b7-01").getBytes(StandardCharsets.UTF_8));

        companion.produceStrings().fromRecords(record);
    }

    @Test
    void ac2TheAgentCallSpanHasTheTraceIdOfTheMessage() {
        UUID claimId = UUID.randomUUID();
        String traceId = "4bf92f3577b34da6a3ce929d0e0e4736";
        sendTracedClaimApproved(claimId, traceId);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(risks.ofClaim(claimId)).hasSize(1);
            assertThat(chatSpans()).extracting(SpanData::getTraceId).contains(traceId);
        });
    }

    @Test
    void ac1TheConsumerSpanHasTheTraceIdOfTheMessage() {
        UUID claimId = UUID.randomUUID();
        String traceId = "4bf92f3577b34da6a3ce929d0e0e4736";
        ProducerRecord<String, String> record = new ProducerRecord<>("claim-approved", claimId.toString(), """
                {"claimId":"%s","policyNumber":"CAR-2024-0042","customerId":"CUST-1001","amount":4800.00,
                "currency":"EUR","approvedAt":"2026-12-10T10:15:30Z","incidentType":"HAIL","region":"FR-69"}"""
                .formatted(claimId));
        record.headers().add("outbox-id", UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8));
        record.headers().add("traceparent",
                ("00-" + traceId + "-00f067aa0ba902b7-01").getBytes(StandardCharsets.UTF_8));

        companion.produceStrings().fromRecords(record);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(risks.ofClaim(claimId)).hasSize(1);
            assertThat(consumerSpans()).extracting(SpanData::getTraceId).contains(traceId);
        });
    }

    @Test
    void ac3TheAgentCallSpanHasTheModelAndTheTokensAndNoText() {
        model.requestedModel("gpt-4o-mini");
        model.reportTokens(120, 30);

        agent.assess("trace-" + UUID.randomUUID(),
                new RiskFacts(IncidentType.HAIL, "FR-IDF", 12, new BigDecimal("48000.00"), 1));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(chatSpans()).hasSize(1));
        SpanData span = chatSpans().getFirst();
        assertThat(span.getAttributes().get(REQUEST_MODEL)).isNotBlank();
        assertThat(span.getAttributes().get(INPUT_TOKENS)).isEqualTo(120L);
        assertThat(span.getAttributes().get(OUTPUT_TOKENS)).isEqualTo(30L);
        String everything = span.getAttributes().toString() + span.getEvents();
        assertThat(everything).doesNotContain("stubbed answer").doesNotContain("FR-IDF").doesNotContain("48000");
    }
}
