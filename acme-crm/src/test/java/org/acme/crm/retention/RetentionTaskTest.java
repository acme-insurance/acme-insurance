package org.acme.crm.retention;

import io.quarkus.test.junit.QuarkusTest;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@QuarkusTest
class RetentionTaskTest {

    @Test
    void ac1_rejectedClaimOfCustomerWithThreePoliciesCreatesOneTask() {
        UUID claimId = UUID.randomUUID();

        publish("claim-rejected", rejected(claimId, "C-1001"), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            List<Map<String, Object>> tasks = tasksOf(claimId);
            assertThat(tasks).hasSize(1);
            assertThat(tasks.getFirst().get("customerId")).isEqualTo("C-1001");
            assertThat((String) tasks.getFirst().get("reason")).contains("3 active policies");
        });
    }

    @Test
    void ac2_rejectedClaimOfCustomerWithOnePolicyCreatesNoTask() {
        UUID claimId = UUID.randomUUID();

        publish("claim-rejected", rejected(claimId, "C-1002"), UUID.randomUUID().toString());
        awaitLaterMessageConsumed();

        assertThat(tasksOf(claimId)).isEmpty();
    }

    @Test
    void ac3_sameMessageDeliveredTwiceCreatesOneTask() {
        UUID claimId = UUID.randomUUID();
        String outboxId = UUID.randomUUID().toString();
        String json = rejected(claimId, "C-1003");

        publish("claim-rejected", json, outboxId);
        publish("claim-rejected", json, outboxId);
        awaitLaterMessageConsumed();

        assertThat(tasksOf(claimId)).hasSize(1);
    }

    @Test
    void ac4_approvedClaimCreatesNoTask() {
        UUID claimId = UUID.randomUUID();

        publish("claim-approved", """
                {"claimId":"%s","policyNumber":"P-1","customerId":"C-1001","amount":4800,"currency":"EUR",
                "approvedAt":"2026-12-01T10:15:30Z"}""".formatted(claimId), UUID.randomUUID().toString());
        awaitLaterMessageConsumed();

        assertThat(tasksOf(claimId)).isEmpty();
    }

    /**
     * Publishes a rejected claim of a customer with no policy after the message under test, on the same partition,
     * and waits until its interaction exists: the earlier messages have then been consumed.
     */
    private static void awaitLaterMessageConsumed() {
        String customerId = "C-" + UUID.randomUUID();
        publish("claim-rejected", rejected(UUID.randomUUID(), customerId), UUID.randomUUID().toString());
        publish("claim-approved", """
                {"claimId":"%s","policyNumber":"P-1","customerId":"%s","amount":1,"currency":"EUR",
                "approvedAt":"2026-12-01T10:15:30Z"}""".formatted(UUID.randomUUID(), customerId),
                UUID.randomUUID().toString());
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(
                io.quarkus.narayana.jta.QuarkusTransaction.requiringNew()
                        .call(() -> org.acme.crm.InteractionEntity.listByCustomerId(customerId))).hasSize(2));
    }

    /**
     * Reads the open tasks of one claim through the {@code claimId} filter, so the result does not depend on the
     * newest-100 page that other tests fill.
     */
    private static List<Map<String, Object>> tasksOf(UUID claimId) {
        return given().queryParam("claimId", claimId).when().get("/retention-tasks").then().statusCode(200)
                .extract().jsonPath().getList("$");
    }

    private static String rejected(UUID claimId, String customerId) {
        return """
                {"claimId":"%s","policyNumber":"P-1","customerId":"%s","rejectedAt":"2026-12-01T10:15:30Z"}"""
                .formatted(claimId, customerId);
    }

    private static void publish(String topic, String json, String outboxId) {
        Map<String, Object> config = Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,
                ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(config)) {
            ProducerRecord<String, String> record = new ProducerRecord<>(topic, "test-key", json);
            record.headers().add("outbox-id", outboxId.getBytes(StandardCharsets.UTF_8));
            producer.send(record);
            producer.flush();
        }
    }
}
