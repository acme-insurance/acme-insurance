package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.acme.api.claims.AdjusterClaimResponse;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Runs {@code demo/fresh-facts.sh --no-pause} on the Compose stack in {@code view} mode, with the fake model server.
 * Each test starts its own stack: one stops Debezium.
 */
class FreshFactsDemoTest {

    private static final String CLAIMS = "http://localhost:8080";
    private static final String POLICY_DATABASE = "acme_policy";

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void ac1TheClaimAfterTheChangeIsDeniedAndTheCoverageIsBack() throws Exception {
        try (FakeOpenAiServer model = new FakeOpenAiServer()) {
            try {
                ComposeStack.up(modelUrl(model));

                ScriptResult result = script(Map.of());

                assertThat(result.exitCode()).as(result.output()).isZero();
                List<ClaimResponse> claims = list(CLAIMS + "/claims?status=AWAITING_ADJUSTER", new TypeReference<>() { });
                assertThat(claims).hasSize(1);
                ClaimResponse claim = claims.getFirst();
                assertThat(claim.status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
                assertThat(claim.proposal().coverage().covered()).isFalse();
                List<AdjusterClaimResponse> queue = list(CLAIMS + "/adjuster/claims", new TypeReference<>() { });
                assertThat(queue).filteredOn(c -> c.id().equals(claim.id())).singleElement()
                        .satisfies(c -> assertThat(c.routingReasons()).anyMatch(r -> r.contains("coverage denied")));
                assertThat(ComposeStack.query(POLICY_DATABASE,
                        "SELECT name, since FROM coverages WHERE policy_number = 'CAR-2024-0042' ORDER BY name"))
                        .containsExactly("COMPREHENSIVE|2026-10-30", "THIRD_PARTY|2024-05-01");
            } finally {
                ComposeStack.down(getClass());
            }
        }
    }

    @Test
    void ac2WithDebeziumStoppedTheScriptSaysTheChangeDidNotReachClaims() throws Exception {
        try (FakeOpenAiServer model = new FakeOpenAiServer()) {
            try {
                ComposeStack.up(modelUrl(model));
                ComposeStack.stop("debezium");

                ScriptResult result = script(Map.of("ACME_DEMO_TIMEOUT_SECONDS", "15"));

                assertThat(result.exitCode()).isNotZero();
                assertThat(result.output()).contains("did not reach Claims");
            } finally {
                ComposeStack.down(getClass());
            }
        }
    }

    private static String modelUrl(FakeOpenAiServer model) {
        return "http://host.docker.internal:" + model.port() + "/v1/";
    }

    private ScriptResult script(Map<String, String> environment) throws Exception {
        Path script = Path.of("..", "demo", "fresh-facts.sh").toAbsolutePath().normalize();
        ProcessBuilder builder = new ProcessBuilder("bash", script.toString(), "--no-pause").redirectErrorStream(true);
        builder.environment().putAll(environment);
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor(10, TimeUnit.MINUTES)).isTrue();
        return new ScriptResult(process.exitValue(), output);
    }

    /**
     * The exit code of the script and its output, standard error included.
     */
    private record ScriptResult(int exitCode, String output) {
    }

    private <T> List<T> list(String url, TypeReference<List<T>> type) throws IOException, InterruptedException {
        HttpResponse<String> response = http.send(
                HttpRequest.newBuilder(URI.create(url)).header("Authorization", DemoUser.DUPONT.authorization())
                        .timeout(Duration.ofSeconds(30)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readValue(response.body(), type);
    }
}
