package org.acme.api.policy;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.awaitility.Awaitility;
import org.awaitility.core.ConditionTimeoutException;
import org.testcontainers.containers.BindMode;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * PostgreSQL with the Policy database, Kafka and Debezium Server, started once for all the Policy topic tests. The
 * Debezium configuration file is the one of {@code compose.yaml}. The containers are removed by Testcontainers when
 * the test JVM ends.
 */
final class PolicyTopicEnvironment {

    private static final Path ROOT = Path.of("..").toAbsolutePath().normalize();
    static final String SEED_POLICY = "CAR-2024-0042";
    /**
     * The coverage the tests insert and delete.
     */
    static final String HAIL = "HAIL";
    static final String HAIL_KEY = "{\"policy_number\":\"" + SEED_POLICY + "\",\"name\":\"" + HAIL + "\"}";

    static Network network;
    static PostgreSQLContainer postgres;
    static KafkaContainer kafka;
    static GenericContainer<?> debezium;
    static List<ConsumerRecord<String, String>> records;
    static List<ConsumerRecord<String, String>> customerRecords;
    static List<ConsumerRecord<String, String>> coverageRecords;

    private PolicyTopicEnvironment() {
    }

    /**
     * Starts the containers on the first call and reads the topics. Later calls do nothing.
     */
    static synchronized void ensureStarted() {
        if (network == null) {
            start();
        }
    }

    private static void start() {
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
            statement.setString(2, HAIL);
            statement.setObject(3, LocalDate.of(2026, 12, 1));
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    static void deleteCoverage() {
        try (Connection connection = DriverManager.getConnection(
                postgres.getJdbcUrl().replace("/" + postgres.getDatabaseName(), "/acme_policy"),
                postgres.getUsername(), postgres.getPassword());
                PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM coverages WHERE policy_number = ? AND name = ?")) {
            statement.setString(1, SEED_POLICY);
            statement.setString(2, HAIL);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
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
        } catch (ConditionTimeoutException e) {
            throw new IllegalStateException("Read " + read.size() + " of " + minimum + " records from " + topic
                    + ", keys: " + read.stream().map(ConsumerRecord::key).toList()
                    + "\nReplication slot: " + replicationSlot()
                    + "\nEnd of the Debezium log:\n" + endOfDebeziumLog(), e);
        }
        return read;
    }

    private static String replicationSlot() {
        try (Connection connection = DriverManager.getConnection(
                postgres.getJdbcUrl().replace("/" + postgres.getDatabaseName(), "/acme_policy"),
                postgres.getUsername(), postgres.getPassword());
                Statement statement = connection.createStatement();
                ResultSet slot = statement.executeQuery("SELECT format('active=%s, confirmed=%s, current=%s', "
                        + "active, confirmed_flush_lsn, pg_current_wal_lsn()) FROM pg_replication_slots")) {
            return slot.next() ? slot.getString(1) : "none";
        } catch (SQLException e) {
            return "unknown, " + e.getMessage();
        }
    }

    private static String endOfDebeziumLog() {
        List<String> lines = debezium.getLogs().lines().toList();
        return String.join("\n", lines.subList(Math.max(0, lines.size() - 60), lines.size()));
    }
}
