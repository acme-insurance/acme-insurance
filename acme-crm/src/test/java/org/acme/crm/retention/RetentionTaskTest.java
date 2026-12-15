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
            List<Map<String, Object>> tasks = tasksOf("C-1001");
            assertThat(tasks).hasSize(1);
            assertThat(tasks.getFirst().get("claimId")).isEqualTo(claimId.toString());
            assertThat((String) tasks.getFirst().get("reason")).contains("3 active policies");
        });
    }

    @Test
    void ac2_rejectedClaimOfCustomerWithOnePolicyCreatesNoTask() {
        publish("claim-rejected", rejected(UUID.randomUUID(), "C-1002"), UUID.randomUUID().toString());
        awaitLaterMessageConsumed();

        assertThat(tasksOf("C-1002")).isEmpty();
    }

    @Test
    void ac3_sameMessageDeliveredTwiceCreatesOneTask() {
        UUID claimId = UUID.randomUUID();
        String outboxId = UUID.randomUUID().toString();
        String json = rejected(claimId, "C-1003");

        publish("claim-rejected", json, outboxId);
        publish("claim-rejected", json, outboxId);
        awaitLaterMessageConsumed();

        assertThat(tasksOf("C-1003")).hasSize(1);
    }

    @Test
    void ac4_approvedClaimCreatesNoTask() {
        UUID claimId = UUID.randomUUID();

        publish("claim-approved", """
                {"claimId":"%s","policyNumber":"P-1","customerId":"C-1001","amount":4800,"currency":"EUR",
                "approvedAt":"2026-12-01T10:15:30Z"}""".formatted(claimId), UUID.randomUUID().toString());
        awaitLaterMessageConsumed();

        // Other tests may open tasks for C-1001 for their own rejected claims: look at this claim only.
        assertThat(tasksOf("C-1001")).noneMatch(task -> claimId.toString().equals(task.get("claimId")));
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

    private static List<Map<String, Object>> tasksOf(String customerId) {
        List<Map<String, Object>> all = given().when().get("/retention-tasks").then().statusCode(200).extract()
                .jsonPath().getList("$");
        return all.stream().filter(task -> customerId.equals(task.get("customerId"))).toList();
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
