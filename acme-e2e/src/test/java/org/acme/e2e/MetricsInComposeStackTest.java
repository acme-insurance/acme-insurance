package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.URI;
import java.net.URLEncoder;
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
    private static final String METRICS_API = "http://localhost:3000/api/datasources/proxy/uid/prometheus/api/v1/";
    private static final String JOBS_API = METRICS_API + "label/job/values";
    private static final String DASHBOARD_API = "http://localhost:3000/api/dashboards/uid/acme-agents";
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
    void metricsOfClaimsPricingAndCrmReachTheStoreAndTheDashboard() throws Exception {
        marie.register();
        marie.approve();
        await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions()
                .untilAsserted(() -> assertThat(marie.outcomeSizes()).containsExactly(1, 1, 1));

        // The applications export metrics at an interval, and the store takes a moment to index them.
        await().atMost(Duration.ofMinutes(3)).pollInterval(Duration.ofSeconds(2)).ignoreExceptions()
                .untilAsserted(() -> assertThat(jobs()).contains("acme-claims", "acme-pricing", "acme-crm"));

        // The queries of the "Acme agents" dashboard, read from Grafana, so the test runs what the presenter sees.
        JsonNode dashboard = get(DASHBOARD_API).path("dashboard");
        assertThat(dashboard.path("title").asString()).isEqualTo("Acme agents");
        await().atMost(Duration.ofMinutes(1)).pollInterval(Duration.ofSeconds(2)).ignoreExceptions()
                .untilAsserted(() -> {
                    assertThat(agents(query(dashboard, "Agent calls per minute", 0))).contains("EstimateAgent",
                            "DamageAgent", "FraudAgent", "CustomerViewAgent", "RiskAgent", "OfferAgent");
                    assertThat(agents(query(dashboard, "Tokens by agent and model", 0))).contains("EstimateAgent",
                            "RiskAgent", "OfferAgent");
                    assertThat(agents(query(dashboard, "Tokens by agent and model", 1))).contains("EstimateAgent",
                            "RiskAgent", "OfferAgent");
                });
    }

    private static String query(JsonNode dashboard, String title, int target) {
        for (JsonNode panel : dashboard.path("panels")) {
            if (title.equals(panel.path("title").asString())) {
                return panel.path("targets").path(target).path("expr").asString();
            }
        }
        throw new AssertionError("No panel " + title);
    }

    /**
     * The {@code agent} of every series that the query returns.
     */
    private List<String> agents(String query) throws Exception {
        JsonNode answer = get(METRICS_API + "query?query=" + URLEncoder.encode(query, StandardCharsets.UTF_8));
        List<String> agents = new ArrayList<>();
        for (JsonNode series : answer.path("data").path("result")) {
            agents.add(series.path("metric").path("agent").asString());
        }
        return agents;
    }

    /**
     * The {@code job} of every series in the metrics store, which is the {@code service.name} of the application.
     */
    private List<String> jobs() throws Exception {
        List<String> jobs = new ArrayList<>();
        for (JsonNode job : get(JOBS_API).path("data")) {
            jobs.add(job.asString());
        }
        return jobs;
    }

    private JsonNode get(String url) throws Exception {
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create(url))
                .header("Authorization", GRAFANA_LOGIN).timeout(Duration.ofSeconds(30)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readTree(response.body());
    }
}
