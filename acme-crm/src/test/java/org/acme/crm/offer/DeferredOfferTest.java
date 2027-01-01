package org.acme.crm.offer;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.agentcall.AgentCallShedException;
import org.acme.crm.InteractionEntity;
import org.acme.crm.policy.ProductType;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Tests that a shed offer is stored as deferred and written again by the retry job, with a test double of the offer
 * agent and the real database.
 */
@QuarkusTest
@TestProfile(DeferredOfferTest.Profile.class)
class DeferredOfferTest {

    public static class Profile implements QuarkusTestProfile {
        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(ControlledOfferAgent.class);
        }
    }

    private static final HailOffer WRITTEN = new HailOffer("Add hail protection.", "Hail claim approved.");

    @Inject
    ControlledOfferAgent agent;

    @Inject
    DeferredOfferRetry retry;

    @BeforeEach
    void clean() {
        QuarkusTransaction.requiringNew().run(() -> HailOfferEntity.deleteAll());
        agent.reset(ControlledOfferAgent::shed);
    }

    @Test
    void ac4_shedOfferIsStoredAsDeferredAndNotListed() {
        UUID claimId = UUID.randomUUID();

        publish(claimId, "C-1001", "CAR-2024-0042");

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(interactionsOf("C-1001")).hasSize(1);
            List<HailOfferEntity> offers = offersOf(claimId);
            assertThat(offers).hasSize(1);
            HailOfferEntity offer = offers.getFirst();
            assertThat(offer.status).isEqualTo(HailOfferStatus.DEFERRED);
            assertThat(offer.text).isNull();
            assertThat(offer.rationale).isNull();
            assertThat(offer.productType).isEqualTo(ProductType.CAR);
            assertThat(offer.yearsAsCustomer).isNotNull();
            assertThat(offer.monthsBeforeRenewal).isNotNull();
        });
        for (HailOfferStatus listed : List.of(HailOfferStatus.PROPOSED, HailOfferStatus.APPROVED,
                HailOfferStatus.REJECTED)) {
            List<String> claims = given().queryParam("status", listed.name()).get("/offers").then().statusCode(200)
                    .extract().jsonPath().getList("claimId");
            assertThat(claims).doesNotContain(claimId.toString());
        }
        String message = given().queryParam("status", "DEFERRED").get("/offers").then().statusCode(400).extract()
                .asString();
        assertThat(message).doesNotContain("DEFERRED");
    }

    @Test
    void ac5_deferredOfferIsWrittenOnceAndListedAsProposed() {
        UUID claimId = UUID.randomUUID();
        seed(claimId, Instant.parse("2026-12-01T10:00:00Z"));
        agent.reset(facts -> WRITTEN);

        retry.run();
        retry.run();

        HailOfferEntity offer = offersOf(claimId).getFirst();
        assertThat(offer.status).isEqualTo(HailOfferStatus.PROPOSED);
        assertThat(offer.text).isEqualTo(WRITTEN.text());
        assertThat(offer.rationale).isEqualTo(WRITTEN.rationale());
        assertThat(agent.calls()).containsExactly(new OfferFacts(ProductType.CAR, 3, 5));
        List<String> claims = given().queryParam("status", "PROPOSED").get("/offers").then().statusCode(200)
                .extract().jsonPath().getList("claimId");
        assertThat(claims).containsOnlyOnce(claimId.toString());
    }

    @Test
    void ac6_aShedRetryStopsTheRunAndKeepsTheNewerOffersDeferred() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID third = UUID.randomUUID();
        seed(third, Instant.parse("2026-12-01T10:03:00Z"));
        seed(first, Instant.parse("2026-12-01T10:01:00Z"));
        seed(second, Instant.parse("2026-12-01T10:02:00Z"));
        AtomicInteger calls = new AtomicInteger();
        agent.reset(facts -> {
            if (calls.incrementAndGet() == 2) {
                throw new AgentCallShedException("shed");
            }
            return WRITTEN;
        });

        retry.run();

        assertThat(offersOf(first).getFirst().status).isEqualTo(HailOfferStatus.PROPOSED);
        assertThat(offersOf(second).getFirst().status).isEqualTo(HailOfferStatus.DEFERRED);
        assertThat(offersOf(third).getFirst().status).isEqualTo(HailOfferStatus.DEFERRED);
        assertThat(agent.calls()).hasSize(2);
    }

    @Test
    void otherFailureLeavesThatOfferDeferredAndTheRunGoesOn() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        seed(first, Instant.parse("2026-12-01T10:01:00Z"));
        seed(second, Instant.parse("2026-12-01T10:02:00Z"));
        AtomicInteger calls = new AtomicInteger();
        agent.reset(facts -> {
            if (calls.incrementAndGet() == 1) {
                throw new IllegalStateException("model failed");
            }
            return WRITTEN;
        });

        retry.run();

        assertThat(offersOf(first).getFirst().status).isEqualTo(HailOfferStatus.DEFERRED);
        assertThat(offersOf(second).getFirst().status).isEqualTo(HailOfferStatus.PROPOSED);
    }

    private static void seed(UUID claimId, Instant createdAt) {
        QuarkusTransaction.requiringNew().run(() -> {
            HailOfferEntity entity = new HailOfferEntity();
            entity.claimId = claimId;
            entity.customerId = "C-1001";
            entity.policyNumber = "CAR-2024-0042";
            entity.status = HailOfferStatus.DEFERRED;
            entity.productType = ProductType.CAR;
            entity.yearsAsCustomer = 3;
            entity.monthsBeforeRenewal = 5;
            entity.createdAt = createdAt;
            entity.persist();
        });
    }

    private static List<InteractionEntity> interactionsOf(String customerId) {
        return QuarkusTransaction.requiringNew().call(() -> InteractionEntity.listByCustomerId(customerId));
    }

    private static List<HailOfferEntity> offersOf(UUID claimId) {
        return QuarkusTransaction.requiringNew().call(() -> HailOfferEntity.listByClaimId(claimId));
    }

    private static void publish(UUID claimId, String customerId, String policyNumber) {
        Map<String, Object> config = Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,
                ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(config)) {
            ProducerRecord<String, String> record = new ProducerRecord<>("claim-approved", "test-key", """
                    {"claimId":"%s","policyNumber":"%s","customerId":"%s","amount":4800,"currency":"EUR",
                    "approvedAt":"2026-12-01T10:15:30Z","incidentType":"HAIL","region":"FR-IDF"}"""
                    .formatted(claimId, policyNumber, customerId));
            record.headers().add("outbox-id", UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8));
            producer.send(record);
            producer.flush();
        }
    }
}
