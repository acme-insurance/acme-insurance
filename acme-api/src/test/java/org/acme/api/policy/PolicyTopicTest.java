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

    private static final Path ROOT = Path.of("..").toAbsolutePath().normalize();
    static final String SEED_POLICY = "CAR-2024-0042";

    static Network network;
    static PostgreSQLContainer postgres;
    static KafkaContainer kafka;
    static GenericContainer<?> debezium;
    static List<ConsumerRecord<String, String>> records;
    static List<ConsumerRecord<String, String>> customerRecords;
    static List<ConsumerRecord<String, String>> coverageRecords;

    @Inject
    protected ObjectMapper mapper;

    @BeforeAll
    static void start() {
        network = Network.newNetwork();
        postgres = new PostgreSQLContainer("postgres:17")
                .withNetwork(network).withNetworkAliases("postgres")
                .withUsername("acme").withPassword("acme")
                .withCommand("postgres", "-c", "wal_level=logical")
                .withCopyFileToContainer(MountableFile.forHostPath(ROOT.resolve("policy-db/10-schema.sql")),
                        "/docker-entrypoint-initdb.d/10-schema.sql")
                .withCopyFileToContainer(MountableFile.forHostPath(ROOT.resolve("policy-db/20-seed.sql")),
                        "/docker-entrypoint-initdb.d/20-seed.sql");
        kafka = new KafkaContainer("apache/kafka:4.2.0").withNetwork(network).withNetworkAliases("kafka");
        postgres.start();
        kafka.start();
        // The configuration file is the one of compose.yaml. Only the Kafka address differs; the database user and password come from the environment, as in compose: the test broker listens on 9093.
        debezium = new GenericContainer<>("quay.io/debezium/server:3.2.0.Final")
                .withNetwork(network)
                .withFileSystemBind(ROOT.resolve("debezium/application.properties").toString(),
                        "/debezium/config/application.properties", BindMode.READ_ONLY)
                .withEnv("DEBEZIUM_SINK_KAFKA_PRODUCER_BOOTSTRAP_SERVERS", "kafka:9093")
                .withEnv("DEBEZIUM_SOURCE_DATABASE_USER", postgres.getUsername())
                .withEnv("DEBEZIUM_SOURCE_DATABASE_PASSWORD", postgres.getPassword())
                .waitingFor(Wait.forLogMessage(".*Snapshot completed.*|.*Snapshot ended.*", 1)
                        .withStartupTimeout(Duration.ofMinutes(3)));
        debezium.start();
        records = readTopic(PolicyRecord.TOPIC, 3);
        customerRecords = readTopic(CustomerRecord.TOPIC, 1);
        insertCoverage();
        // Six seed rows, then the inserted one.
        coverageRecords = readTopic(CoverageRecord.TOPIC, 7);
    }

    private static void insertCoverage() {
        try (Connection connection = DriverManager.getConnection(
                postgres.getJdbcUrl().replace("/" + postgres.getDatabaseName(), "/acme_policy"),
                postgres.getUsername(), postgres.getPassword());
                PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO coverages (policy_number, name, since) VALUES (?, ?, ?)")) {
            statement.setString(1, SEED_POLICY);
            statement.setString(2, "HAIL");
            statement.setObject(3, LocalDate.of(2026, 12, 1));
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    @AfterAll
    static void stop() {
        debezium.stop();
        kafka.stop();
        postgres.stop();
        network.close();
    }

    static List<ConsumerRecord<String, String>> readTopic(String topic, int minimum) {
        Properties properties = new Properties();
        properties.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
        properties.put(ConsumerConfig.GROUP_ID_CONFIG, "policy-topic-test-" + topic + "-" + UUID.randomUUID());
        properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        properties.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        properties.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        List<ConsumerRecord<String, String>> read = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(properties)) {
            consumer.subscribe(List.of(topic));
            Awaitility.await().atMost(Duration.ofMinutes(2)).until(() -> {
                consumer.poll(Duration.ofMillis(500)).forEach(read::add);
                return read.size() >= minimum;
            });
        }
        return read;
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
        String key = "{\"policy_number\":\"CAR-2024-0042\",\"name\":\"HAIL\"}";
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
