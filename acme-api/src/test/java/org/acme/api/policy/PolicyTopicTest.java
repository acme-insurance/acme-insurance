package org.acme.api.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.BindMode;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Starts PostgreSQL with the Policy database, Kafka and Debezium Server, with the Debezium configuration file of
 * {@code compose.yaml}, and reads the policy topic.
 */
@QuarkusTest
class PolicyTopicTest {

    private static final String SEED_POLICY = PolicyTopicEnvironment.SEED_POLICY;

    @Inject
    protected ObjectMapper mapper;

    private static List<ConsumerRecord<String, String>> records;
    private static List<ConsumerRecord<String, String>> customerRecords;
    private static List<ConsumerRecord<String, String>> coverageRecords;

    @BeforeAll
    static void start() {
        PolicyTopicEnvironment.ensureStarted();
        records = PolicyTopicEnvironment.records;
        customerRecords = PolicyTopicEnvironment.customerRecords;
        coverageRecords = PolicyTopicEnvironment.coverageRecords;
    }

    /**
     * AC1.
     */
    @Test
    void theSeedPolicyIsOnTheTopicKeyedByItsNumber() {
        assertThat(records).extracting(ConsumerRecord::topic).containsOnly("acme_policy.policies");
        assertThat(records).filteredOn(r -> "\"CAR-2024-0042\"".equals(r.key())).hasSize(1);
        JsonNode value = mapper.readTree(records.stream().filter(r -> "\"CAR-2024-0042\"".equals(r.key()))
                .findFirst().orElseThrow().value());
        assertThat(value.get("number").asString()).isEqualTo(SEED_POLICY);
    }

    /**
     * AC2.
     */
    @Test
    void noRecordHoldsTheMedicalNotes() {
        assertThat(records).hasSizeGreaterThanOrEqualTo(3);
        for (ConsumerRecord<String, String> policyRecord : records) {
            assertThat(mapper.readTree(policyRecord.value()).has("medical_notes")).isFalse();
            assertThat(policyRecord.value()).doesNotContain("hypertension");
        }
    }

    /**
     * AC3, and AC2 of the delete marker.
     */
    @Test
    void aRecordReadsIntoPolicyRecord() {
        String json = records.stream().filter(r -> "\"CAR-2024-0042\"".equals(r.key())).findFirst().orElseThrow().value();
        PolicyRecord policy = mapper.readValue(json, PolicyRecord.class);

        assertThat(policy.number()).isEqualTo(SEED_POLICY);
        assertThat(policy.customerId()).isEqualTo("C-1001");
        assertThat(policy.type()).isEqualTo("CAR");
        assertThat(policy.region()).isEqualTo("FR-69");
        assertThat(policy.startDate()).isEqualTo(LocalDate.of(2024, 5, 1));
        assertThat(policy.endDate()).isEqualTo(LocalDate.of(2027, 4, 30));
        assertThat(policy.deductible()).isEqualTo(300);
        assertThat(policy.limit()).isEqualTo(18000);
        assertThat(policy.sourceLsn()).isPositive();
        assertThat(policy.sourceTsMs()).isPositive();
        assertThat(policy.deleted()).isFalse();
    }

    /**
     * AC1.
     */
    @Test
    void anInsertedCoverageIsOnTheCoverageTopicWithItsPosition() {
        String key = PolicyTopicEnvironment.HAIL_KEY;
        ConsumerRecord<String, String> inserted = coverageRecords.stream().filter(r -> key.equals(r.key()))
                .findFirst().orElseThrow();
        JsonNode value = mapper.readTree(inserted.value());

        assertThat(value.get("name").asString()).isEqualTo("HAIL");
        assertThat(value.get("source_lsn").asLong()).isPositive();
        assertThat(value.get("source_ts_ms").asLong()).isPositive();
    }

    /**
     * AC2.
     */
    @Test
    void marieCustomerIsOnTheCustomerTopicKeyedByItsId() {
        assertThat(customerRecords).filteredOn(r -> "\"C-1001\"".equals(r.key())).hasSize(1);
    }

    /**
     * AC3.
     */
    @Test
    void coverageAndCustomerRecordsReadIntoTheirAcmeApiRecords() {
        String coverageJson = coverageRecords.stream()
                .filter(r -> "{\"policy_number\":\"CAR-2024-0042\",\"name\":\"COMPREHENSIVE\"}".equals(r.key()))
                .findFirst().orElseThrow().value();
        CoverageRecord coverage = mapper.readValue(coverageJson, CoverageRecord.class);
        assertThat(coverage.policyNumber()).isEqualTo(SEED_POLICY);
        assertThat(coverage.name()).isEqualTo("COMPREHENSIVE");
        assertThat(coverage.since()).isEqualTo(LocalDate.of(2026, 10, 30));
        assertThat(coverage.sourceLsn()).isPositive();
        assertThat(coverage.sourceTsMs()).isPositive();
        assertThat(coverage.deleted()).isFalse();

        String customerJson = customerRecords.stream().filter(r -> "\"C-1001\"".equals(r.key()))
                .findFirst().orElseThrow().value();
        CustomerRecord customer = mapper.readValue(customerJson, CustomerRecord.class);
        assertThat(customer.id()).isEqualTo("C-1001");
        assertThat(customer.firstName()).isEqualTo("Marie");
        assertThat(customer.lastName()).isEqualTo("Laurent");
        assertThat(customer.customerSince()).isEqualTo(LocalDate.of(2014, 3, 1));
        assertThat(customer.sourceLsn()).isPositive();
        assertThat(customer.sourceTsMs()).isPositive();
        assertThat(customer.deleted()).isFalse();
    }
}
