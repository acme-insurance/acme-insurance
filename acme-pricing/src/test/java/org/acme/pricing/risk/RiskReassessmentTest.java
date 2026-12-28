package org.acme.pricing.risk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.acme.api.pricing.RiskLevel;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.pricing.ClaimApprovedConsumer;
import org.acme.pricing.LossEntity;
import org.acme.llm.StubChatModel;
import org.acme.promptversion.PromptVersions;
import io.smallrye.reactive.messaging.kafka.api.IncomingKafkaRecordMetadata;
import org.acme.api.claims.ClaimApproved;
import org.acme.api.claims.IncidentType;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.kafka.InjectKafkaCompanion;
import io.quarkus.test.kafka.KafkaCompanionResource;
import io.smallrye.reactive.messaging.kafka.companion.KafkaCompanion;
import jakarta.inject.Inject;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Marie's approved claim through the real consumer, the real database and a stub chat model.
 */
@QuarkusTest
@WithTestResource(KafkaCompanionResource.class)
class RiskReassessmentTest {

    private static final String ANSWER = """
            {"level":"MEDIUM","rationale":"Several hail losses in the region and one on the policy."}""";

    @InjectKafkaCompanion
    KafkaCompanion companion;

    @Inject
    ClaimApprovedConsumer consumer;

    @Inject
    StubChatModel model;

    @Inject
    Risks risks;

    @Inject
    AuditLog auditLog;

    @Inject
    PromptVersions promptVersions;

    @Inject
    ObjectMapper mapper;

    @BeforeEach
    void resetModel() {
        model.reset();
        model.answerWith(() -> ANSWER);
        model.reportTokens(120, 30);
    }

    @Test
    void ac1MariesApprovedClaimStoresAMediumRiskWithTheRationale() {
        UUID claimId = UUID.randomUUID();

        publish("risk-ac1-" + claimId, claimId, "CUST-1001");

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            List<RiskEntity> stored = risks.ofClaim(claimId);
            assertThat(stored).hasSize(1);
            assertThat(stored.getFirst().policyNumber).isEqualTo("CAR-2024-0042");
            assertThat(stored.getFirst().level).isEqualTo(RiskLevel.MEDIUM);
            assertThat(stored.getFirst().rationale)
                    .isEqualTo("Several hail losses in the region and one on the policy.");
        });
    }

    @Test
    void ac1TheModelIsAskedWithTheIncidentTheRegionAndTheCounts() {
        UUID claimId = UUID.randomUUID();

        publish("risk-facts-" + claimId, claimId, "CUST-1002");

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(risks.ofClaim(claimId)).hasSize(1));
        String prompt = String.join("\n", model.messages());
        assertThat(prompt).contains("incidentType: HAIL", "region: FR-69", "lossesInRegion: ", "lossesOnPolicy: ");
    }

    @Test
    void ac2ThePromptHoldsNoNameNoCustomerIdNoPolicyNumberNoClaimId() {
        UUID claimId = UUID.randomUUID();
        String customerId = "CUST-" + UUID.randomUUID();

        publish("risk-ac2-" + claimId, claimId, customerId);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(risks.ofClaim(claimId)).hasSize(1));
        String prompt = String.join("\n", model.messages());
        assertThat(prompt).isNotBlank().doesNotContain(customerId).doesNotContain("CAR-2024-0042")
                .doesNotContain(claimId.toString()).doesNotContainIgnoringCase("marie");
    }

    @Test
    void ac3TheCallIsInTheAuditLogWithModelPromptVersionInputAndOutput() throws Exception {
        UUID claimId = UUID.randomUUID();

        publish("risk-ac3-" + claimId, claimId, "CUST-1003");

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(risks.ofClaim(claimId)).hasSize(1));
        List<AuditEntry> entries = auditLog.entriesOf(claimId.toString());
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().action()).isEqualTo("agent-call");
        assertThat(entries.getFirst().actor()).isEqualTo("RiskAgent");
        JsonNode details = mapper.readTree(entries.getFirst().details());
        assertThat(details.get("model").asString()).isEqualTo("gpt-4o-mini");
        assertThat(details.get("promptVersion").asString()).isEqualTo(promptVersions.of(RiskAgent.class));
        assertThat(details.get("input").get("region").asString()).isEqualTo("FR-69");
        assertThat(details.get("output").get("level").asString()).isEqualTo("MEDIUM");
        assertThat(details.get("tokenUsage").get("inputTokens").asInt()).isEqualTo(120);
        assertThat(details.get("tokenUsage").get("outputTokens").asInt()).isEqualTo(30);
    }

    @Test
    void ac2ABlankRationaleThenAValidAnswerStoresTheRiskWithTheTokensOfBothRequests() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        model.answerWith(() -> calls.getAndIncrement() == 0 ? "{\"level\":\"LOW\",\"rationale\":\"  \"}" : ANSWER);
        UUID claimId = UUID.randomUUID();

        publish("risk-ac2b-" + claimId, claimId, "CUST-1008");

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(risks.ofClaim(claimId)).hasSize(1));
        assertThat(risks.ofClaim(claimId).getFirst().level).isEqualTo(RiskLevel.MEDIUM);
        List<AuditEntry> entries = auditLog.entriesOf(claimId.toString());
        assertThat(entries).hasSize(1);
        JsonNode usage = mapper.readTree(entries.getFirst().details()).get("tokenUsage");
        assertThat(model.requests()).hasSize(2);
        assertThat(usage.get("inputTokens").asInt()).isEqualTo(240);
        assertThat(usage.get("outputTokens").asInt()).isEqualTo(60);
    }

    @Test
    void ac1ARationaleOf2001CharactersThenAValidAnswerStoresTheSecondAnswerAfterTwoRequests() {
        AtomicInteger calls = new AtomicInteger();
        model.answerWith(() -> calls.getAndIncrement() == 0 ? riskAnswer(2001) : ANSWER);
        UUID claimId = UUID.randomUUID();

        publish("risk-long-" + claimId, claimId, "CUST-1009");

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(risks.ofClaim(claimId)).hasSize(1));
        assertThat(model.requests()).hasSize(2);
        assertThat(risks.ofClaim(claimId).getFirst().rationale)
                .isEqualTo("Several hail losses in the region and one on the policy.");
    }

    @Test
    void ac3ARationaleOfExactly2000CharactersIsStoredAfterOneRequest() {
        model.answerWith(() -> riskAnswer(2000));
        UUID claimId = UUID.randomUUID();

        publish("risk-limit-" + claimId, claimId, "CUST-1010");

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(risks.ofClaim(claimId)).hasSize(1));
        assertThat(model.requests()).hasSize(1);
        assertThat(risks.ofClaim(claimId).getFirst().rationale).hasSize(2000);
    }

    private static String riskAnswer(int rationaleLength) {
        return "{\"level\":\"LOW\",\"rationale\":\"" + "a".repeat(rationaleLength) + "\"}";
    }

    @Test
    void ac4AModelThatAlwaysFailsKeepsTheLossStoresNoRiskAndDeadLettersTheMessage() {
        model.answerWith(() -> {
            throw new IllegalStateException("model down");
        });
        UUID claimId = UUID.randomUUID();
        String json = claimJson(claimId, "CUST-1004");

        publish("risk-ac4-" + claimId, json);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertDeadLettered(json));
        assertThat(QuarkusTransaction.requiringNew().call(() -> LossEntity.findByClaimId(claimId))).hasSize(1);
        assertThat(risks.ofClaim(claimId)).isEmpty();
    }

    @Test
    void ac5TheSameMessageDeliveredTwiceStoresOneRiskWithOneModelCall() {
        UUID claimId = UUID.randomUUID();
        var record = new ConsumerRecord<>("claim-approved", 0, 0L, "key", claimJson(claimId, "CUST-1005"));
        record.headers().add("outbox-id", ("risk-ac5-" + claimId).getBytes(StandardCharsets.UTF_8));
        var kafka = new IncomingKafkaRecordMetadata<>(record, "claim-approved");
        var event = new ClaimApproved(claimId, "CAR-2024-0042", "CUST-1005", new java.math.BigDecimal("4800.00"),
                "EUR", java.time.Instant.parse("2026-12-10T10:15:30Z"), IncidentType.HAIL, "FR-69");

        // Called directly, one after the other: through Kafka the second copy can start before the first risk is stored.
        consumer.consume(event, kafka);
        consumer.consume(event, kafka);

        assertThat(risks.ofClaim(claimId)).hasSize(1);
        assertThat(model.requests()).hasSize(1);
    }

    @Test
    void noTransactionIsOpenWhileTheModelAnswers() {
        AtomicBoolean transactionDuringCall = new AtomicBoolean(true);
        model.answerWith(() -> {
            transactionDuringCall.set(QuarkusTransaction.isActive());
            return ANSWER;
        });
        UUID claimId = UUID.randomUUID();

        publish("risk-tx-" + claimId, claimId, "CUST-1007");

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(risks.ofClaim(claimId)).hasSize(1));
        assertThat(transactionDuringCall).isFalse();
    }

    private void assertDeadLettered(String json) {
        var task = companion.consumeStrings().withProp("group.id", "test-dlq-" + UUID.randomUUID())
                .withProp("auto.offset.reset", "earliest").fromTopics("claim-approved-dlq");
        try {
            await().atMost(Duration.ofSeconds(30)).untilAsserted(
                    () -> assertThat(task.getRecords()).extracting(r -> r.value()).contains(json));
        } finally {
            task.stop();
        }
    }

    private void publish(String outboxId, UUID claimId, String customerId) {
        publish(outboxId, claimJson(claimId, customerId));
    }

    private void publish(String outboxId, String json) {
        var record = new ProducerRecord<String, String>("claim-approved", "key", json);
        record.headers().add("outbox-id", outboxId.getBytes(StandardCharsets.UTF_8));
        companion.produceStrings().fromRecords(record).awaitCompletion();
    }

    private static String claimJson(UUID claimId, String customerId) {
        return """
                {"claimId":"%s","policyNumber":"CAR-2024-0042","customerId":"%s","amount":4800.00,\
                "currency":"EUR","approvedAt":"2026-12-10T10:15:30Z","incidentType":"HAIL","region":"FR-69"}"""
                .formatted(claimId, customerId);
    }
}
