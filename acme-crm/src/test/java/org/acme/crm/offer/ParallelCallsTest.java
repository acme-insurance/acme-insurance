package org.acme.crm.offer;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.acme.llm.StubChatModel;
import io.quarkus.narayana.jta.QuarkusTransaction;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;

/**
 * A burst of approved hail claims against a limit of one agent call, an age limit of 2.5 s for unprocessed messages and a
 * model that needs 0.5 s: the consumer must not take more messages than it can process.
 */
@QuarkusTest
@TestProfile(ParallelCallsTest.OneCallAtATime.class)
class ParallelCallsTest {

    public static class OneCallAtATime implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("acme.agents.max-parallel-calls", "1",
                    "mp.messaging.incoming.claim-approved.throttled.unprocessed-record-max-age.ms", "2500",
                    // The startup check wants the age limit above the call timeout plus the model timeout.
                    "acme.llm.call-timeout", "1", "acme.llm.timeout", "PT0.5S",
                    "mp.messaging.incoming.claim-approved.auto.commit.interval.ms", "500");
        }
    }

    @Inject
    StubChatModel model;
    @AfterAll
    static void releaseModel() {
        io.quarkus.arc.Arc.container().instance(StubChatModel.class).get().release();
    }

    @Test
    void ac4EightApprovedHailClaimsSentTogetherStoreEightOffersAndTheApplicationStaysUp() {
        model.reset();
        model.answerWith(() -> {
            try {
                // The slow model of the scenario: each call takes 0.5 s, so the last of the 8 messages waits 3.5 s.
                TimeUnit.MILLISECONDS.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
            return "{\"text\":\"Add hail protection.\",\"rationale\":\"Hail claim approved.\"}";
        });
        List<UUID> claims = java.util.stream.IntStream.range(0, 8).mapToObj(i -> UUID.randomUUID()).toList();

        publish(claims);

        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> {
            given().get("/q/health/ready").then().statusCode(200);
            given().get("/q/health/live").then().statusCode(200);
            assertThat(claims).allSatisfy(claim -> assertThat(offersOf(claim)).hasSize(1));
        });
    }

    private static List<HailOfferEntity> offersOf(UUID claimId) {
        return QuarkusTransaction.requiringNew().call(() -> HailOfferEntity.listByClaimId(claimId));
    }

    private static void publish(List<UUID> claims) {
        Map<String, Object> config = Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,
                ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(config)) {
            for (UUID claim : claims) {
                ProducerRecord<String, String> record = new ProducerRecord<>("claim-approved", "key", """
                        {"claimId":"%s","policyNumber":"CAR-2024-0042","customerId":"C-1001","amount":4800,"currency":"EUR",\
                        "approvedAt":"2026-12-01T10:15:30Z","incidentType":"HAIL","region":"FR-IDF"}"""
                        .formatted(claim));
                record.headers().add("outbox-id", UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8));
                producer.send(record);
            }
            producer.flush();
        }
    }
}
