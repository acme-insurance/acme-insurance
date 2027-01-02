package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.PaymentResponse;
import org.acme.api.crm.InteractionResponse;
import org.acme.api.pricing.LossResponse;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Registers Marie's hail claim on the Compose stack and approves it. Shared by the end-to-end tests that only need the
 * claim to be approved.
 */
final class MarieClaimDriver {

    static final String CLAIMS = "http://localhost:8080";
    static final String PRICING = "http://localhost:8085";
    static final String CRM = "http://localhost:8090";

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();
    private UUID claimId;

    /**
     * Waits for the three applications, registers the claim and waits until an adjuster can decide.
     */
    void register() throws Exception {
        for (String base : List.of(CLAIMS, PRICING, CRM)) {
            await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions()
                    .untilAsserted(() -> assertThat(get(base + "/q/health/ready").statusCode()).isEqualTo(200));
        }
        Map<String, Object> registration = Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20",
                "incidentType", "HAIL",
                "description", "Hail damaged the roof, the hood and the windscreen",
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
        HttpResponse<String> created = post(DemoUser.MARIE, CLAIMS + "/claims", registration);
        assertThat(created.statusCode()).isEqualTo(201);
        claimId = mapper.readValue(created.body(), ClaimResponse.class).id();
        await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions()
                .untilAsserted(() -> assertThat(status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER));
    }

    /**
     * Approves the claim for 4800.00 EUR.
     */
    void approve() throws Exception {
        Map<String, Object> decision = Map.of("outcome", "APPROVED", "amount", "4800.00", "adjuster", "j.dupont",
                "rationale", "The repair estimate is fair.");
        assertThat(post(DemoUser.DUPONT, CLAIMS + "/claims/" + claimId + "/decision", decision).statusCode()).isEqualTo(200);
    }

    /**
     * The id of the registered claim.
     */
    UUID claimId() {
        return claimId;
    }

    /**
     * The number of payments in Claims, losses in Pricing and interactions in CRM for the claim.
     */
    List<Integer> outcomeSizes() throws Exception {
        return List.of(count(CLAIMS + "/claims/" + claimId + "/payments"),
                count(PRICING + "/claims/" + claimId + "/losses"),
                count(CRM + "/claims/" + claimId + "/interactions"));
    }

    /**
     * Checks that the claim has one payment, one loss and one interaction, and that the payment and the loss are for
     * the approved amount.
     */
    void assertOnceForTheApprovedAmount() throws Exception {
        List<PaymentResponse> payments = list(CLAIMS + "/claims/" + claimId + "/payments", new TypeReference<>() { });
        assertThat(payments).hasSize(1);
        assertThat(payments.getFirst().amount()).isEqualByComparingTo(new BigDecimal("4800.00"));
        assertThat(payments.getFirst().currency()).isEqualTo("EUR");
        List<LossResponse> losses = list(PRICING + "/claims/" + claimId + "/losses", new TypeReference<>() { });
        assertThat(losses).hasSize(1);
        assertThat(losses.getFirst().amount()).isEqualByComparingTo(new BigDecimal("4800.00"));
        List<InteractionResponse> interactions = list(CRM + "/claims/" + claimId + "/interactions",
                new TypeReference<>() { });
        assertThat(interactions).hasSize(1);
    }

    private <T> List<T> list(String url, TypeReference<List<T>> type) throws Exception {
        HttpResponse<String> response = get(DemoUser.DUPONT, url);
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readValue(response.body(), type);
    }

    /**
     * The trace ids of the risk assessments of the claim in the audit log of Pricing, without the entries that have none.
     * They belong to the trace of the approval. The audit entries of Claims belong to the trace of the assessment, which
     * ends before the adjuster decides.
     */
    List<String> approvalTraceIds() throws Exception {
        Instant now = Instant.now();
        HttpResponse<String> response = get(DemoUser.OPERATOR, PRICING + "/audit/agent-calls?actor=RiskAgent&from="
                + now.minus(Duration.ofHours(1)) + "&to=" + now.plus(Duration.ofMinutes(1)));
        assertThat(response.statusCode()).isEqualTo(200);
        List<JsonNode> entries = mapper.readValue(response.body(), new TypeReference<>() { });
        return entries.stream().filter(entry -> claimId.toString().equals(entry.path("subject").asString()))
                .map(entry -> entry.path("details").path("traceId").asString(""))
                .filter(id -> !id.isBlank()).distinct().toList();
    }

    private ClaimStatus status() throws Exception {
        return mapper.readValue(get(DemoUser.DUPONT, CLAIMS + "/claims/" + claimId).body(), ClaimResponse.class).status();
    }

    private int count(String url) throws Exception {
        HttpResponse<String> response = get(DemoUser.DUPONT, url);
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readTree(response.body()).size();
    }

    HttpResponse<String> get(String url) throws IOException, InterruptedException {
        return http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> get(DemoUser user, String url) throws IOException, InterruptedException {
        return http.send(HttpRequest.newBuilder(URI.create(url)).header("Authorization", user.authorization())
                .timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(DemoUser user, String url, Object body) throws IOException, InterruptedException {
        return http.send(HttpRequest.newBuilder(URI.create(url)).header("Content-Type", "application/json")
                .header("Authorization", user.authorization())
                .timeout(Duration.ofSeconds(30)).POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                .build(), HttpResponse.BodyHandlers.ofString());
    }
}
