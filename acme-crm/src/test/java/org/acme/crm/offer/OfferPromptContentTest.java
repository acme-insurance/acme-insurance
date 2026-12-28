package org.acme.crm.offer;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import org.acme.crm.policy.ActivePolicies;
import org.acme.crm.policy.FakeActivePolicies;
import org.acme.crm.policy.PolicyFacts;
import org.acme.llm.StubChatModel;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Checks the messages that the real {@link OfferAgent} sends to the model for an approved hail claim: they hold the
 * facts of the offer and neither the customer name nor the claim id.
 */
@QuarkusTest
class OfferPromptContentTest {

    private static final String CUSTOMER_NAME = "Jeanne Dupont-Marchand";

    private static final String POLICY_NUMBER = "CAR-PROMPT-0001";

    private static final int YEARS = 7;

    private static final int MONTHS = 5;

    private static final String ANSWER = """
            {"text":"Add hail protection to your car policy.",
             "rationale":"Hail claim approved on a car policy without the option."}
            """;

    @Inject
    StubChatModel model;

    @BeforeEach
    void resetModel() {
        model.reset();
    }

    @Test
    void ac1_theMessagesHoldTheProductTypeTheYearsAsCustomerAndTheMonthsBeforeRenewal() {
        model.answerWith(() -> ANSWER);

        publishAndAwaitOffer(UUID.randomUUID());

        String messages = String.join("\n", model.messages());
        assertThat(messages).contains("productType: CAR", "yearsAsCustomer: " + YEARS,
                "monthsBeforeRenewal: " + MONTHS);
    }

    @Test
    void ac2_noMessageHoldsTheCustomerNameOrTheClaimId() {
        model.answerWith(() -> ANSWER);
        UUID claimId = UUID.randomUUID();

        publishAndAwaitOffer(claimId);

        assertThat(model.messages()).isNotEmpty()
                .noneMatch(message -> message.contains(CUSTOMER_NAME))
                .noneMatch(message -> message.contains(claimId.toString()));
    }

    private void publishAndAwaitOffer(UUID claimId) {
        publish(claimId);
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(
                QuarkusTransaction.requiringNew().call(() -> HailOfferEntity.listByClaimId(claimId))).hasSize(1));
    }

    private static void publish(UUID claimId) {
        String json = """
                {"claimId":"%s","policyNumber":"%s","customerId":"%s","amount":4800,"currency":"EUR",
                "approvedAt":"2026-12-01T10:15:30Z","incidentType":"HAIL","region":"FR-IDF"}"""
                .formatted(claimId, POLICY_NUMBER, CUSTOMER_NAME);
        Map<String, Object> config = Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,
                ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(config)) {
            ProducerRecord<String, String> record = new ProducerRecord<>("claim-approved", "test-key", json);
            record.headers().add("outbox-id", UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8));
            producer.send(record);
            producer.flush();
        }
    }

    /**
     * Answers for the known customer and its policy, and delegates every other id to the fake. The policy has the
     * facts of a car policy of the sample file.
     */
    @Alternative
    @Priority(100)
    @ApplicationScoped
    static class KnownCustomerPolicies implements ActivePolicies {

        private static final String SAMPLE_POLICY = "CAR-2024-0042";

        private final FakeActivePolicies fake;

        KnownCustomerPolicies(FakeActivePolicies fake) {
            this.fake = fake;
        }

        @Override
        public int countActive(String customerId) {
            return fake.countActive(customerId);
        }

        @Override
        public Optional<PolicyFacts> findFacts(String policyNumber) {
            return fake.findFacts(POLICY_NUMBER.equals(policyNumber) ? SAMPLE_POLICY : policyNumber);
        }

        @Override
        public OptionalInt monthsBeforeRenewal(String policyNumber) {
            return POLICY_NUMBER.equals(policyNumber) ? OptionalInt.of(MONTHS) : fake.monthsBeforeRenewal(policyNumber);
        }

        @Override
        public OptionalInt yearsAsCustomer(String customerId) {
            return CUSTOMER_NAME.equals(customerId) ? OptionalInt.of(YEARS) : fake.yearsAsCustomer(customerId);
        }
    }
}
