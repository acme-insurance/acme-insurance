package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Who may do what on the Compose stack, and who each step is recorded for (ADR 0019).
 */
class SecurityInComposeStackTest {

    private static final String CLAIMS = MarieClaimDriver.CLAIMS;
    private static final String CONSOLE = "http://localhost:8070";

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();
    private final MarieClaimDriver marie = new MarieClaimDriver();
    private FakeOpenAiServer model;

    @BeforeEach
    void startModel() {
        model = new FakeOpenAiServer();
    }

    @AfterEach
    void stopStack() {
        ComposeStack.down(getClass());
        model.close();
    }

    @Test
    void ac1Ac3Ac4TheDefaultStackAsksForASignInAndRecordsWhoEachStepIsFor() throws Exception {
        ComposeStack.up(modelUrl());

        assertThat(anonymous(CLAIMS + "/claims")).isEqualTo(401);
        assertThat(anonymous(CONSOLE + "/")).isEqualTo(401);
        assertThat(anonymous(CONSOLE + "/api/claims/claims")).isEqualTo(401);
        assertThat(marie.get(DemoUser.MARIE, CONSOLE + "/api/claims/claims").statusCode()).isEqualTo(200);
        assertThat(marie.get(DemoUser.MARIE, CONSOLE + "/api/claims/adjuster/claims").statusCode()).isEqualTo(403);
        assertThat(marie.get(DemoUser.DUPONT, CONSOLE + "/api/claims/adjuster/claims").statusCode()).isEqualTo(200);

        marie.register();
        marie.approve();

        List<JsonNode> trail = mapper.readValue(
                marie.get(DemoUser.REGULATOR, CLAIMS + "/claims/" + marie.claimId() + "/audit").body(),
                new TypeReference<>() { });
        assertThat(trail).filteredOn(entry -> "FraudAgent".equals(entry.path("actor").asString())).singleElement()
                .satisfies(entry -> assertRecordedFor(entry, "marie"));
        assertThat(trail).filteredOn(entry -> "decision".equals(entry.path("action").asString())).singleElement()
                .satisfies(entry -> assertRecordedFor(entry, "dupont"));
    }

    @Test
    void ac5WithTheSettingOffTheStackIsOpen() throws Exception {
        ComposeStack.up(modelUrl(), Map.of("ACME_SECURITY_ENABLED", "false"));

        assertThat(anonymous(CLAIMS + "/claims")).isEqualTo(200);
        assertThat(anonymous(CLAIMS + "/adjuster/claims")).isEqualTo(200);
        assertThat(anonymous(CONSOLE + "/")).isEqualTo(200);
        assertThat(anonymous(CONSOLE + "/api/claims/claims")).isEqualTo(200);
    }

    private static void assertRecordedFor(JsonNode entry, String person) {
        assertThat(entry.path("onBehalfOf").asString()).isEqualTo(person);
        assertThat(entry.path("workload").asString()).isEqualTo("acme-claims");
    }

    private int anonymous(String url) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).build(),
                HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    private String modelUrl() {
        return "http://host.docker.internal:" + model.port() + "/v1/";
    }
}
