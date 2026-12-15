package org.acme.crm;

import io.quarkus.test.junit.QuarkusTest;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.eclipse.microprofile.config.ConfigProvider;
import io.quarkus.narayana.jta.QuarkusTransaction;
import org.acme.api.claims.ClaimOutcome;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@QuarkusTest
class InteractionResourceTest {

    @Test
    void ac1_decidedClaimHasOneInteractionWithItsOutcome() {
        UUID claimId = UUID.randomUUID();

        publish("claim-approved", """
                {"claimId":"%s","policyNumber":"P-1","customerId":"C-5001","amount":4800,"currency":"EUR",
                "approvedAt":"2026-12-01T10:15:30Z"}""".formatted(claimId));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            List<Map<String, Object>> interactions = interactionsOf(claimId);
            assertThat(interactions).hasSize(1);
            assertThat(interactions.getFirst().get("outcome")).isEqualTo("APPROVED");
            assertThat(interactions.getFirst().get("claimId")).isEqualTo(claimId.toString());
        });
    }

    @Test
    void ac2_claimWithoutInteractionHasEmptyList() {
        assertThat(interactionsOf(UUID.randomUUID())).isEmpty();
    }

    @Test
    void ac1_everyStoredOutcomeIsReadAsItsMatchingClaimOutcome() {
        for (InteractionOutcome outcome : InteractionOutcome.values()) {
            UUID claimId = UUID.randomUUID();
            QuarkusTransaction.requiringNew().run(() -> {
                InteractionEntity entity = new InteractionEntity();
                entity.outboxId = UUID.randomUUID().toString();
                entity.customerId = "C-5002";
                entity.claimId = claimId;
                entity.policyNumber = "P-2";
                entity.outcome = outcome;
                entity.decidedAt = Instant.parse("2026-12-01T10:15:30Z");
                entity.persist();
            });

            List<Map<String, Object>> interactions = interactionsOf(claimId);

            assertThat(interactions).hasSize(1);
            assertThat(interactions.getFirst().get("outcome")).isEqualTo(ClaimOutcome.valueOf(outcome.name()).name());
        }
    }

    private static List<Map<String, Object>> interactionsOf(UUID claimId) {
        return given().when().get("/claims/{id}/interactions", claimId).then().statusCode(200).extract()
                .jsonPath().getList("$");
    }

    private static void publish(String topic, String json) {
        Map<String, Object> config = Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,
                ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(config)) {
            ProducerRecord<String, String> record = new ProducerRecord<>(topic, "test-key", json);
            record.headers().add("outbox-id", UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8));
            producer.send(record);
            producer.flush();
        }
    }
}
