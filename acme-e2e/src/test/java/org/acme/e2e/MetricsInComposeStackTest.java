package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Marie's claim on the Compose stack with the metrics receiver (ADR 0016). The model is a local fake server.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MetricsInComposeStackTest {

    /**
     * The metrics store of {@code lgtm}, reached through the Grafana data source proxy.
     */
    private static final String JOBS_API = "http://localhost:3000/api/datasources/proxy/uid/prometheus/api/v1/label/job/values";
    private static final String GRAFANA_LOGIN = "Basic "
            + Base64.getEncoder().encodeToString("admin:admin".getBytes(StandardCharsets.UTF_8));

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();
    private final MarieClaimDriver marie = new MarieClaimDriver();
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
    void ac1TheMetricsStoreHoldsMetricsOfClaimsPricingAndCrm() throws Exception {
        marie.register();
        marie.approve();
        await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions()
                .untilAsserted(() -> assertThat(marie.outcomeSizes()).containsExactly(1, 1, 1));

        // The applications export metrics at an interval, and the store takes a moment to index them.
        await().atMost(Duration.ofMinutes(3)).pollInterval(Duration.ofSeconds(2)).ignoreExceptions()
                .untilAsserted(() -> assertThat(jobs()).contains("acme-claims", "acme-pricing", "acme-crm"));
    }

    /**
     * The {@code job} of every series in the metrics store, which is the {@code service.name} of the application.
     */
    private List<String> jobs() throws Exception {
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create(JOBS_API))
                .header("Authorization", GRAFANA_LOGIN).timeout(Duration.ofSeconds(30)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        List<String> jobs = new ArrayList<>();
        for (JsonNode job : mapper.readTree(response.body()).path("data")) {
            jobs.add(job.asString());
        }
        return jobs;
    }
}
