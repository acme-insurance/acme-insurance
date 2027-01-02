package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import tools.jackson.databind.ObjectMapper;

/**
 * Claims keeps working from its Policy read tables while Policy and Debezium are down, and gets the changes it missed
 * once they are back (ADR 0013). The Policy database shares its PostgreSQL server with the applications, so "down" means
 * that it refuses every connection. The tests run in order: each one builds on the state left by the one before.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PolicyOutageTest {

    private static final String CLAIMS = "http://localhost:8080";
    private static final String POLICY_DATABASE = "acme_policy";
    private static final String CLAIMS_DATABASE = "acme_claims";
    private static final String MARIE_POLICY = "CAR-2024-0042";
    private static final String NEW_POLICY = "CAR-2026-0099";

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();
    private FakeOpenAiServer model;

    @BeforeAll
    void startStack() {
        model = new FakeOpenAiServer();
        ComposeStack.up("http://host.docker.internal:" + model.port() + "/v1/");
    }

    @AfterAll
    void stopStack() {
        ComposeStack.down(getClass());
        model.close();
    }

    @Test
    @Order(1)
    void aClaimIsAssessedWhilePolicyAndDebeziumAreDownEvenAfterARestartOfClaims() throws Exception {
        ComposeStack.stop("debezium");
        acceptPolicyConnections(false);
        ComposeStack.restartClaims();
        await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions()
                .untilAsserted(() -> assertThat(send(HttpRequest.newBuilder(URI.create(CLAIMS + "/q/health/ready")))
                        .statusCode()).isEqualTo(200));

        assertThat(coveredAfterAssessment(MARIE_POLICY)).isTrue();
    }

    @Test
    @Order(2)
    void debeziumCatchesUpOnTheChangesMadeWhileItWasStopped() throws Exception {
        acceptPolicyConnections(true);
        ComposeStack.query(POLICY_DATABASE,
                "DELETE FROM coverages WHERE policy_number = '" + MARIE_POLICY + "' AND name = 'COMPREHENSIVE'");
        ComposeStack.query(POLICY_DATABASE, "INSERT INTO policies (number, customer_id, type, region, start_date, "
                + "end_date, deductible, \"limit\") VALUES ('" + NEW_POLICY
                + "', 'C-1001', 'CAR', 'FR-69', '2026-01-01', '2027-12-31', 300, 18000)");
        ComposeStack.query(POLICY_DATABASE, "INSERT INTO coverages (policy_number, name, since) VALUES ('" + NEW_POLICY
                + "', 'COMPREHENSIVE', '2026-01-01')");
        assertThat(coveragesInClaims(MARIE_POLICY)).containsExactly("COMPREHENSIVE", "THIRD_PARTY");

        ComposeStack.upServices("debezium");

        awaitCoveragesInClaims(MARIE_POLICY, "THIRD_PARTY");
        awaitCoveragesInClaims(NEW_POLICY, "COMPREHENSIVE");
        await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(1)).untilAsserted(() ->
                assertThat(ComposeStack.query(CLAIMS_DATABASE,
                        "SELECT number FROM policy_read WHERE number = '" + NEW_POLICY + "'"))
                        .containsExactly(NEW_POLICY));
        assertThat(coveredAfterAssessment(MARIE_POLICY)).isFalse();
        assertThat(coveredAfterAssessment(NEW_POLICY)).isTrue();
    }

    @Test
    @Order(3)
    void aCoverageThatIsPutBackCoversTheNextClaim() throws Exception {
        ComposeStack.query(POLICY_DATABASE, "INSERT INTO coverages (policy_number, name, since) VALUES ('" + MARIE_POLICY
                + "', 'COMPREHENSIVE', '2026-10-30')");

        awaitCoveragesInClaims(MARIE_POLICY, "COMPREHENSIVE", "THIRD_PARTY");
        assertThat(coveredAfterAssessment(MARIE_POLICY)).isTrue();
    }

    private static void acceptPolicyConnections(boolean accept) {
        ComposeStack.query("postgres", "ALTER DATABASE " + POLICY_DATABASE + " ALLOW_CONNECTIONS " + accept);
    }

    /**
     * Files a hail claim, waits for the adjuster step and tells whether the proposal is covered.
     */
    private boolean coveredAfterAssessment(String policyNumber) throws Exception {
        Map<String, Object> registration = Map.of(
                "policyNumber", policyNumber,
                "incidentDate", "2026-11-20",
                "incidentType", "HAIL",
                "description", "Hail damaged the roof, the hood and the windscreen",
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
        HttpResponse<String> created = send(HttpRequest.newBuilder(URI.create(CLAIMS + "/claims"))
                .header("Authorization", DemoUser.MARIE.authorization())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(registration))));
        assertThat(created.statusCode()).isEqualTo(201);
        UUID id = mapper.readValue(created.body(), ClaimResponse.class).id();

        await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions().untilAsserted(() ->
                assertThat(claim(id).status()).isNotIn(ClaimStatus.REGISTERED, ClaimStatus.ASSESSING));
        assertThat(claim(id).status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        return claim(id).proposal().coverage().covered();
    }

    private ClaimResponse claim(UUID id) throws Exception {
        return mapper.readValue(send(HttpRequest.newBuilder(URI.create(CLAIMS + "/claims/" + id))
                .header("Authorization", DemoUser.MARIE.authorization())).body(),
                ClaimResponse.class);
    }

    private static void awaitCoveragesInClaims(String policyNumber, String... names) {
        await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(1)).untilAsserted(() ->
                assertThat(coveragesInClaims(policyNumber)).containsExactly(names));
    }

    private static List<String> coveragesInClaims(String policyNumber) {
        return ComposeStack.query(CLAIMS_DATABASE,
                "SELECT name FROM coverage_read WHERE policy_number = '" + policyNumber + "' ORDER BY name");
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return http.send(request.timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.ofString());
    }
}
