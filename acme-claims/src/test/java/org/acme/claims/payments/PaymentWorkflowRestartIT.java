package org.acme.claims.payments;

import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.kafka.ConfluentKafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The payment workflow state survives a restart (ADR 0010). Dev Services and the {@code drop-and-create} test profile
 * cannot keep a database across two starts, so this test starts its own PostgreSQL and Kafka containers and runs the
 * packaged application twice against them. It runs in the {@code integration-test} phase, after the package step.
 */
class PaymentWorkflowRestartIT {

    private static final String POLICY = "CAR-2024-0042";
    private static final Path RUNNER = Path.of("target", "quarkus-app", "quarkus-run.jar").toAbsolutePath();

    private static PostgreSQLContainer postgres;
    private static ConfluentKafkaContainer kafka;

    private final List<Process> processes = new ArrayList<>();

    @BeforeAll
    static void startContainers() {
        postgres = new PostgreSQLContainer("postgres:17");
        kafka = new ConfluentKafkaContainer("confluentinc/cp-kafka:7.8.0");
        postgres.start();
        kafka.start();
    }

    @AfterAll
    static void stopContainers() {
        if (kafka != null) {
            kafka.stop();
        }
        if (postgres != null) {
            postgres.stop();
        }
    }

    @Test
    void ac1AndAc2AWaitingInstanceSurvivesARestartAndNoSecondPaymentIsRecorded() throws Exception {
        Process first = startApplication();
        UUID claimId = insertApprovedClaim();
        publishClaimApproved(claimId);
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertThat(claimStatus(claimId))
                .isEqualTo("PAYMENT_REJECTED"));
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(waitingInstances(claimId)).isEqualTo(1));

        stop(first);
        startApplication();

        await().during(Duration.ofSeconds(10)).atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(waitingInstances(claimId)).as("workflow instances that wait for a corrected IBAN").isEqualTo(1);
            assertThat(claimStatus(claimId)).isEqualTo("PAYMENT_REJECTED");
            assertThat(paymentsOf(claimId)).as("payments recorded for the claim").isEqualTo(1);
        });
    }

    @AfterEach
    void stopApplications() {
        processes.forEach(Process::destroyForcibly);
    }

    private Process startApplication() throws IOException {
        int port = freePort();
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Dquarkus.http.port=" + port,
                "-Dquarkus.datasource.jdbc.url=" + postgres.getJdbcUrl(),
                "-Dquarkus.datasource.username=" + postgres.getUsername(),
                "-Dquarkus.datasource.password=" + postgres.getPassword(),
                "-Dkafka.bootstrap.servers=" + kafka.getBootstrapServers(),
                "-Dquarkus.hibernate-orm.schema-management.strategy=update",
                "-Dacme.payments.fake.invalid-iban-policies=" + POLICY,
                "-jar", RUNNER.toString());
        builder.environment().put("OPENAI_API_KEY", "not-configured");
        builder.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.INHERIT);
        Process process = builder.start();
        processes.add(process);
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest ready = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/q/health/ready")).build();
        await().atMost(Duration.ofSeconds(90)).ignoreExceptions().untilAsserted(() -> assertThat(
                client.send(ready, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200));
        return process;
    }

    private static void stop(Process process) throws InterruptedException {
        process.destroy();
        assertThat(process.waitFor(30, TimeUnit.SECONDS)).as("application stopped").isTrue();
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static Connection connection() throws SQLException {
        return DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    }

    private static UUID insertApprovedClaim() throws SQLException {
        UUID id = UUID.randomUUID();
        try (Connection c = connection(); PreparedStatement s = c.prepareStatement("""
                insert into claim (id, version, policynumber, registeredat, incidentdate, incidenttype, description,
                    status, decisionoutcome, decisionamount, decisionrationale, decidedat)
                values (?, 0, ?, now(), current_date, 'HAIL', 'Hail damaged the car', 'APPROVED', 'APPROVED', 4800.00,
                    'The repair estimate is fair.', now())""")) {
            s.setObject(1, id);
            s.setString(2, POLICY);
            s.executeUpdate();
        }
        return id;
    }

    private static void publishClaimApproved(UUID claimId) {
        Map<String, Object> config = Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers(),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        String json = """
                {"claimId":"%s","policyNumber":"%s","customerId":"C-1001","amount":4800.00,
                "currency":"EUR","approvedAt":"2026-12-01T10:15:30Z"}""".formatted(claimId, POLICY);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(config)) {
            ProducerRecord<String, String> record = new ProducerRecord<>("claim-approved", claimId.toString(), json);
            record.headers().add("outbox-id", UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8));
            producer.send(record);
            producer.flush();
        }
    }

    private static String claimStatus(UUID claimId) throws SQLException {
        return query("select status from claim where id = ?", claimId, String.class);
    }

    private static int paymentsOf(UUID claimId) throws SQLException {
        return query("select count(*) from payment where claimid = ?", claimId, Long.class).intValue();
    }

    /**
     * Counts the persisted payment workflow instances of one claim that wait for a corrected IBAN: their input holds the
     * claim id, they ran {@code mark-waiting} and did not pass {@code wait-for-correction}.
     */
    private static int waitingInstances(UUID claimId) throws SQLException {
        return query("""
                select count(*) from workflowinstanceentity i
                where i.workflowname = 'claim-payment'
                  and exists (select 1 from taskinfoentity t where t.workflowinstanceid = i.instanceid
                      and t.jsonpointer = 'do/2/mark-waiting')
                  and not exists (select 1 from taskinfoentity t where t.workflowinstanceid = i.instanceid
                      and t.jsonpointer = 'do/3/wait-for-correction')
                  and position(convert_to(?, 'UTF8') in i.input) > 0""", claimId.toString(), Long.class).intValue();
    }

    private static <T> T query(String sql, Object parameter, Class<T> type) throws SQLException {
        try (Connection c = connection(); PreparedStatement s = c.prepareStatement(sql)) {
            s.setObject(1, parameter);
            try (ResultSet rs = s.executeQuery()) {
                return rs.next() ? rs.getObject(1, type) : null;
            }
        }
    }
}
