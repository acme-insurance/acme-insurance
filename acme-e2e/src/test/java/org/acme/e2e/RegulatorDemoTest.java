package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Runs {@code demo/regulator.sh} on the Compose stack, with the fake model server. Three hail claims, whose canned
 * estimate names "Carrosserie Martin - Lyon", are filed and approved in {@code @BeforeAll}. Each test then runs the script.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RegulatorDemoTest {

    private static final String CLAIMS = "http://localhost:8080";
    private static final String GARAGE = "Carrosserie Martin - Lyon";
    private static final String RATIONALE = "The repair estimate is fair.";
    private static final int CLAIM_COUNT = 3;
    private static final BigDecimal AMOUNT = new BigDecimal("4800.00");

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();
    private FakeOpenAiServer model;
    private final List<UUID> claimIds = new ArrayList<>();

    @BeforeAll
    void startStackAndDecideClaims() throws Exception {
        model = new FakeOpenAiServer();
        ComposeStack.up("http://host.docker.internal:" + model.port() + "/v1/");
        Map<String, Object> registration = Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20",
                "incidentType", "HAIL",
                "description", "Hail damaged the roof, the hood and the windscreen",
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
        for (int i = 0; i < CLAIM_COUNT; i++) {
            HttpResponse<String> created = send(post(DemoUser.MARIE, CLAIMS + "/claims", registration));
            assertThat(created.statusCode()).isEqualTo(201);
            claimIds.add(mapper.readValue(created.body(), ClaimResponse.class).id());
        }
        Map<String, Object> decision = Map.of("outcome", "APPROVED", "amount", AMOUNT.toPlainString(),
                "adjuster", "j.dupont", "rationale", RATIONALE);
        for (UUID id : claimIds) {
            await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions()
                    .untilAsserted(() -> assertThat(status(id)).isEqualTo(ClaimStatus.AWAITING_ADJUSTER));
            assertThat(send(post(DemoUser.DUPONT, CLAIMS + "/claims/" + id + "/decision", decision)).statusCode()).isEqualTo(200);
        }
    }

    @AfterAll
    void stopStack() {
        ComposeStack.down(getClass());
        model.close();
    }

    @Test
    void ac1TheScriptGivesTheNumberOfClaimsAndTheirApprovedTotal() throws Exception {
        ScriptResult result = regulator(GARAGE);

        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(result.output()).contains("Decided claims: 3").contains("Approved amount: 14400.00 EUR");
    }

    @Test
    void ac2TheScriptGivesTheRoutingReasonsAndTheAdjusterRationale() throws Exception {
        ScriptResult result = regulator(GARAGE);

        assertThat(result.exitCode()).as(result.output()).isZero();
        List<String> reasons = routingReasons(claimIds.getFirst());
        assertThat(reasons).isNotEmpty();
        assertThat(result.output()).contains(reasons).contains(RATIONALE);
    }

    @Test
    void ac3AGarageWithoutDecidedClaimEndsWithAFailure() throws Exception {
        ScriptResult result = regulator("Garage Inconnu");

        assertThat(result.exitCode()).isNotZero();
        assertThat(result.output()).containsIgnoringCase("no decided claim");
    }

    private List<String> routingReasons(UUID id) throws Exception {
        JsonNode trail = mapper.readTree(send(HttpRequest.newBuilder(URI.create(CLAIMS + "/claims/" + id + "/audit"))
                .header("Authorization", DemoUser.REGULATOR.authorization()))
                .body());
        List<String> reasons = new ArrayList<>();
        for (JsonNode entry : trail) {
            if ("routing".equals(entry.path("action").asString())) {
                mapper.readTree(entry.path("details").asString()).path("reasons")
                        .forEach(reason -> reasons.add(reason.asString()));
            }
        }
        return reasons;
    }

    private ClaimStatus status(UUID id) throws Exception {
        return mapper.readValue(send(HttpRequest.newBuilder(URI.create(CLAIMS + "/claims/" + id))
                .header("Authorization", DemoUser.DUPONT.authorization())).body(),
                new TypeReference<ClaimResponse>() { }).status();
    }

    private ScriptResult regulator(String garage) throws Exception {
        Path script = Path.of("..", "demo", "regulator.sh").toAbsolutePath().normalize();
        Process process = new ProcessBuilder("bash", script.toString(), garage).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor(1, TimeUnit.MINUTES)).isTrue();
        return new ScriptResult(process.exitValue(), output);
    }

    /**
     * The exit code of {@code demo/regulator.sh} and its output, standard error included.
     */
    private record ScriptResult(int exitCode, String output) {
    }

    private HttpRequest.Builder post(DemoUser user, String url, Object body) {
        return HttpRequest.newBuilder(URI.create(url)).header("Authorization", user.authorization()).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return http.send(request.timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.ofString());
    }
}
