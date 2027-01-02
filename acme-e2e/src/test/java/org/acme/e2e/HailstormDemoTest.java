package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Runs {@code demo/hailstorm.sh --claims 50} on the Compose stack, with the fake model server. Each test starts its own
 * stack, because the fake model server differs.
 */
class HailstormDemoTest {

    private static final String CLAIMS = "http://localhost:8080";
    private static final int STORM = 50;
    /**
     * The limit the test gives to Claims. It differs from the default, so the test shows that Claims applies it.
     */
    private static final int PARALLEL_LIMIT = 3;
    private static final Set<ClaimStatus> ASSESSING = Set.of(ClaimStatus.REGISTERED, ClaimStatus.ASSESSING);

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void ac1AllTheClaimsLeaveRegisteredAndAssessing() throws Exception {
        try (FakeOpenAiServer model = new FakeOpenAiServer()) {
            model.delay(Duration.ofMillis(200));
            try {
                ComposeStack.up(modelUrl(model));

                ScriptResult result = script();

                assertThat(result.exitCode()).as(result.output()).isZero();
                List<ClaimStatus> statuses = statuses();
                assertThat(statuses).hasSize(STORM);
                assertThat(statuses).doesNotContainAnyElementsOf(ASSESSING);
                assertThat(statuses).doesNotContain(ClaimStatus.ASSESSMENT_FAILED);
            } finally {
                ComposeStack.down(getClass());
            }
        }
    }

    @Test
    void ac2ClaimsNeverRunsMoreAssessmentsThanTheLimit() throws Exception {
        try (FakeOpenAiServer model = new FakeOpenAiServer()) {
            model.delay(Duration.ofMillis(200));
            try {
                ComposeStack.up(modelUrl(model),
                        Map.of("ACME_CLAIMS_MAX_PARALLEL_ASSESSMENTS", String.valueOf(PARALLEL_LIMIT)));

                ScriptResult result = script();

                assertThat(result.exitCode()).as(result.output()).isZero();
                assertThat(model.maxInFlight()).isGreaterThan(1).isLessThanOrEqualTo(PARALLEL_LIMIT);
            } finally {
                ComposeStack.down(getClass());
            }
        }
    }

    @Test
    void ac3RefusedRequestsDoNotFailAnyClaim() throws Exception {
        try (FakeOpenAiServer model = new FakeOpenAiServer()) {
            model.delay(Duration.ofMillis(200));
            model.refuseNext(3);
            try {
                ComposeStack.up(modelUrl(model));

                ScriptResult result = script();

                assertThat(result.exitCode()).as(result.output()).isZero();
                assertThat(statuses()).hasSize(STORM).doesNotContain(ClaimStatus.ASSESSMENT_FAILED);
            } finally {
                ComposeStack.down(getClass());
            }
        }
    }

    @Test
    void ac4TheAdjusterQueueAnswersWithinOneSecondWhileTheModelIsSlow() throws Exception {
        List<QueueCall> calls = new CopyOnWriteArrayList<>();
        try (FakeOpenAiServer model = new FakeOpenAiServer()) {
            model.delay(Duration.ofSeconds(2));
            try {
                ComposeStack.up(modelUrl(model));

                ScriptResult result;
                try (ScheduledExecutorService reader = Executors.newSingleThreadScheduledExecutor()) {
                    reader.scheduleAtFixedRate(() -> calls.add(readAdjusterQueue()), 0, 1, TimeUnit.SECONDS);
                    // The script ends when no claim is REGISTERED or ASSESSING. Closing the executor stops the reads.
                    result = script();
                }

                assertThat(result.exitCode()).as(result.output()).isZero();
                assertThat(statuses()).hasSize(STORM).doesNotContainAnyElementsOf(ASSESSING);
                assertThat(calls).as("reads during the storm").hasSizeGreaterThan(10);
                assertThat(calls).allSatisfy(call -> {
                    assertThat(call.status()).isEqualTo(200);
                    assertThat(call.duration()).isLessThanOrEqualTo(Duration.ofSeconds(1));
                });
            } finally {
                ComposeStack.down(getClass());
            }
        }
    }

    /**
     * One read of the adjuster queue: the HTTP status, {@code -1} when the call failed, and how long the call took.
     */
    private record QueueCall(int status, Duration duration) {
    }

    private QueueCall readAdjusterQueue() {
        HttpRequest request = HttpRequest.newBuilder(URI.create(CLAIMS + "/adjuster/claims?page=0"))
                .header("Authorization", DemoUser.DUPONT.authorization())
                .timeout(Duration.ofSeconds(30)).build();
        long start = System.nanoTime();
        int status;
        try {
            status = http.send(request, HttpResponse.BodyHandlers.ofString()).statusCode();
        } catch (Exception e) {
            status = -1;
        }
        return new QueueCall(status, Duration.ofNanos(System.nanoTime() - start));
    }

    private static String modelUrl(FakeOpenAiServer model) {
        return "http://host.docker.internal:" + model.port() + "/v1/";
    }

    private ScriptResult script() throws Exception {
        Path script = Path.of("..", "demo", "hailstorm.sh").toAbsolutePath().normalize();
        Process process = new ProcessBuilder("bash", script.toString(), "--claims", String.valueOf(STORM))
                .redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor(15, TimeUnit.MINUTES)).isTrue();
        return new ScriptResult(process.exitValue(), output);
    }

    /**
     * The exit code of the script and its output, standard error included.
     */
    private record ScriptResult(int exitCode, String output) {
    }

    /**
     * The statuses of all the claims of the stack, read page by page. The stack is new, so they are the claims of the
     * script.
     */
    private List<ClaimStatus> statuses() throws Exception {
        List<ClaimStatus> all = new java.util.ArrayList<>();
        for (int page = 0;; page++) {
            HttpResponse<String> response = http.send(
                    HttpRequest.newBuilder(URI.create(CLAIMS + "/claims?page=" + page))
                            .header("Authorization", DemoUser.DUPONT.authorization()).timeout(Duration.ofSeconds(30))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(200);
            List<ClaimResponse> claims = mapper.readValue(response.body(), new TypeReference<>() { });
            if (claims.isEmpty()) {
                return all;
            }
            claims.stream().map(ClaimResponse::status).forEach(all::add);
        }
    }
}
