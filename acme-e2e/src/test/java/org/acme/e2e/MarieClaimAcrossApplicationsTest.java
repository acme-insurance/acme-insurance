package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.FraudLevel;
import org.acme.api.claims.PaymentResponse;
import org.acme.api.crm.InteractionResponse;
import org.acme.api.pricing.LossResponse;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Marie's hail claim across Claims, Pricing and CRM, on the Compose stack. The model is a local fake server. The
 * tests run in order: each one builds on the state left by the one before.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class MarieClaimAcrossApplicationsTest {

    private static final String CLAIMS = "http://localhost:8080";
    private static final String PRICING = "http://localhost:8085";
    private static final String CRM = "http://localhost:8090";

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();
    private FakeOpenAiServer model;
    private UUID claimId;
    private long offerId;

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
    void ac1MarieClaimReachesAwaitingAdjusterWithTheFraudFlag() throws Exception {
        for (String base : List.of(CLAIMS, PRICING, CRM)) {
            await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions()
                    .untilAsserted(() -> assertThat(send(HttpRequest.newBuilder(URI.create(base + "/q/health/ready")))
                            .statusCode()).isEqualTo(200));
        }
        Map<String, Object> registration = Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20",
                "incidentType", "HAIL",
                "description", "Hail damaged the roof, the hood and the windscreen",
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
        HttpResponse<String> created = send(post(DemoUser.MARIE, CLAIMS + "/claims", registration));
        assertThat(created.statusCode()).isEqualTo(201);
        claimId = mapper.readValue(created.body(), ClaimResponse.class).id();

        await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions()
                .untilAsserted(() -> assertThat(claim().status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER));
        assertThat(claim().proposal().fraud().level()).isEqualTo(FraudLevel.MEDIUM);
    }

    @Test
    @Order(2)
    void ac2ApprovalReachesPaymentsPricingAndCrmOnce() throws Exception {
        Map<String, Object> decision = Map.of("outcome", "APPROVED", "amount", "4800.00", "adjuster", "j.dupont",
                "rationale", "The repair estimate is fair.");
        assertThat(send(post(DemoUser.DUPONT, CLAIMS + "/claims/" + claimId + "/decision", decision)).statusCode()).isEqualTo(200);

        await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions().untilAsserted(() -> {
            assertThat(payments()).hasSize(1);
            assertThat(losses()).hasSize(1);
            assertThat(interactions()).hasSize(1);
        });
        assertOnceForTheApprovedAmount();
    }

    @Test
    @Order(3)
    void offerAc1ApprovedClaimGivesOneProposedOfferWithTheCannedText() throws Exception {
        await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions()
                .untilAsserted(() -> assertThat(offersOfTheClaim("PROPOSED")).hasSize(1));
        OfferView offer = offersOfTheClaim("PROPOSED").getFirst();
        assertThat(offer.text()).isEqualTo(cannedOfferText());
        offerId = offer.id();
    }

    @Test
    @Order(4)
    void offerAc2SalesRepApprovalMovesTheOfferOutOfProposed() throws Exception {
        Map<String, Object> decision = Map.of("outcome", "APPROVED", "salesRep", "s.martin",
                "reason", "Marie is a long-standing customer.");
        assertThat(send(post(DemoUser.DUPONT, CRM + "/offers/" + offerId + "/decision", decision)).statusCode()).isEqualTo(200);

        assertThat(offersOfTheClaim("PROPOSED")).isEmpty();
        assertThat(offersOfTheClaim("APPROVED")).extracting(OfferView::id).containsExactly(offerId);
    }

    @Test
    @Order(5)
    void ac3RestartingClaimsDoesNotDuplicateAnything() throws Exception {
        ComposeStack.restartClaims();
        await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions()
                .untilAsserted(() -> assertThat(send(HttpRequest.newBuilder(URI.create(CLAIMS + "/q/health/ready")))
                        .statusCode()).isEqualTo(200));
        Thread.sleep(Duration.ofSeconds(30));

        assertOnceForTheApprovedAmount();
    }

    @Test
    @Order(6)
    void ac4TheModelNeverReceivedTheMedicalNotes() {
        assertThat(model.requests()).hasSizeGreaterThanOrEqualTo(5);
        assertThat(model.requests()).anyMatch(request -> request.contains("retention offer"));
        assertThat(model.requests()).noneMatch(request -> request.contains("hypertension"));
        assertThat(model.requests()).noneMatch(request -> request.contains("medicalNotes"));
    }

    @Test
    @Order(7)
    void whyAc1TheOutputHoldsTheRoutingReasonsAndTheDecisionOfTheAdjuster() throws Exception {
        List<JsonNode> trail = auditTrail();
        JsonNode routing = details(trail, "routing").getFirst();
        assertThat(routing.path("reasons")).isNotEmpty();

        ScriptResult result = why(claimId.toString());

        assertThat(result.exitCode()).isZero();
        routing.path("reasons").forEach(reason -> assertThat(result.output()).contains(reason.asString()));
        assertThat(result.output()).contains("dupont", "The repair estimate is fair.");
    }

    @Test
    @Order(8)
    void whyAc2TheOutputNamesTheModelAndThePromptVersionOfEachAgentCall() throws Exception {
        List<JsonNode> calls = details(auditTrail(), "agent-call");
        assertThat(calls).isNotEmpty();

        ScriptResult result = why(claimId.toString());

        assertThat(result.exitCode()).isZero();
        for (JsonNode call : calls) {
            assertThat(result.output()).contains(call.path("model").asString(), call.path("promptVersion").asString());
        }
    }

    @Test
    @Order(9)
    void whyAc3AnUnknownClaimEndsWithAFailureAndSaysNoAuditTrailWasFound() throws Exception {
        ScriptResult result = why(UUID.randomUUID().toString());

        assertThat(result.exitCode()).isNotZero();
        assertThat(result.output()).containsIgnoringCase("no audit trail");
    }

    @Test
    @Order(10)
    void costAc1TheOutputHasALineForEachAgentOfTheThreeApplications() throws Exception {
        ScriptResult result = tokenCost(Duration.ofMinutes(5));

        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(result.output()).contains("RiskAgent", "OfferAgent", "FraudAgent", "DamageAgent", "EstimateAgent");
    }

    @Test
    @Order(11)
    void costAc2TheLinesAndTheTotalAreThePricedCostOfTheFakeModelCalls() throws Exception {
        long calls = model.requests().size();
        long input = calls * FakeOpenAiServer.INPUT_TOKENS;
        long output = calls * FakeOpenAiServer.OUTPUT_TOKENS;
        ScriptResult result = tokenCost(Duration.ofMinutes(5));

        assertThat(result.exitCode()).as(result.output()).isZero();
        // The label, calls, input, output, no usage and EUR columns. The fake model reports a usage for every call.
        List<List<String>> lines = result.output().lines().map(line -> List.of(line.trim().split("\\s+")))
                .filter(fields -> fields.size() == 8 && List.of("Claims", "Pricing", "CRM").contains(fields.getFirst()))
                .toList();
        assertThat(lines).isNotEmpty();
        BigDecimal total = BigDecimal.ZERO;
        for (List<String> fields : lines) {
            // The script prints the cost of a line rounded to 6 decimals, as the endpoint does.
            BigDecimal expected = pricedCost(Long.parseLong(fields.get(4)), Long.parseLong(fields.get(5)));
            // A priced line shows a cost, even when its few calls cost less than a cent: only an unpriced one shows "-".
            assertThat(fields.get(7)).as(String.join(" ", fields)).isNotEqualTo("-").isEqualTo(expected.toPlainString());
            total = total.add(expected);
        }
        assertThat(totalFields(result)).containsExactly("Total", String.valueOf(calls), String.valueOf(input),
                String.valueOf(output), "0", total.toPlainString());
    }

    /**
     * The cost in EUR of the given tokens at the price of {@code gpt-4o-mini} in {@code compose.yaml}: 0.15 EUR per
     * million input tokens and 0.60 EUR per million output tokens, rounded to 6 decimals.
     */
    private static BigDecimal pricedCost(long input, long output) {
        return new BigDecimal("0.15").multiply(BigDecimal.valueOf(input))
                .add(new BigDecimal("0.60").multiply(BigDecimal.valueOf(output)))
                .divide(BigDecimal.valueOf(1_000_000), 6, RoundingMode.HALF_UP);
    }

    @Test
    @Order(13)
    void costAc4AStoppedCrmEndsWithAFailureAndIsNamed() throws Exception {
        ComposeStack.stop("acme-crm");

        ScriptResult result = tokenCost(Duration.ofMinutes(5));

        assertThat(result.exitCode()).isNotZero();
        assertThat(result.output()).contains("CRM");
    }

    /**
     * The fields of the {@code Total} line, in the order of the columns.
     */
    private static List<String> totalFields(ScriptResult result) {
        String total = result.output().lines().filter(line -> line.startsWith("Total")).findFirst().orElseThrow();
        return List.of(total.trim().split("\\s+"));
    }

    /**
     * Runs {@code demo/token-cost.sh} with the given extra arguments.
     */
    private ScriptResult tokenCost(Duration timeout, String... arguments) throws Exception {
        Path script = Path.of("..", "demo", "token-cost.sh").toAbsolutePath().normalize();
        List<String> command = new java.util.ArrayList<>(List.of("bash", script.toString()));
        command.addAll(List.of(arguments));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor(timeout.toSeconds(), TimeUnit.SECONDS)).isTrue();
        return new ScriptResult(process.exitValue(), output);
    }

    private List<JsonNode> auditTrail() throws Exception {
        HttpResponse<String> response = send(get(CLAIMS + "/claims/" + claimId + "/audit"));
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readValue(response.body(), new TypeReference<>() { });
    }

    /**
     * The details of the entries with the given action. The details of an entry are JSON text.
     */
    private List<JsonNode> details(List<JsonNode> trail, String action) {
        return trail.stream().filter(entry -> action.equals(entry.path("action").asString()))
                .map(entry -> mapper.readTree(entry.path("details").asString())).toList();
    }

    private ScriptResult why(String id) throws Exception {
        Path script = Path.of("..", "demo", "why.sh").toAbsolutePath().normalize();
        Process process = new ProcessBuilder("bash", script.toString(), id).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor(30, TimeUnit.SECONDS)).isTrue();
        return new ScriptResult(process.exitValue(), output);
    }

    /**
     * The exit code of {@code demo/why.sh} and its output, standard error included.
     */
    private record ScriptResult(int exitCode, String output) {
    }

    private void assertOnceForTheApprovedAmount() throws Exception {
        List<PaymentResponse> payments = payments();
        assertThat(payments).hasSize(1);
        assertThat(payments.getFirst().amount()).isEqualByComparingTo(new BigDecimal("4800.00"));
        assertThat(payments.getFirst().currency()).isEqualTo("EUR");
        List<LossResponse> losses = losses();
        assertThat(losses).hasSize(1);
        assertThat(losses.getFirst().amount()).isEqualByComparingTo(new BigDecimal("4800.00"));
        assertThat(interactions()).hasSize(1);
    }

    private ClaimResponse claim() throws Exception {
        return mapper.readValue(send(get(CLAIMS + "/claims/" + claimId)).body(),
                ClaimResponse.class);
    }

    private List<PaymentResponse> payments() throws Exception {
        return list(CLAIMS + "/claims/" + claimId + "/payments", new TypeReference<>() { });
    }

    private List<LossResponse> losses() throws Exception {
        return list(PRICING + "/claims/" + claimId + "/losses", new TypeReference<>() { });
    }

    private List<OfferView> offersOfTheClaim(String status) throws Exception {
        List<OfferView> offers = list(CRM + "/offers?status=" + status, new TypeReference<>() { });
        return offers.stream().filter(offer -> claimId.equals(offer.claimId())).toList();
    }

    private String cannedOfferText() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/canned/offer.json")) {
            return mapper.readTree(new String(in.readAllBytes(), StandardCharsets.UTF_8)).path("text").asString();
        }
    }

    /**
     * The fields of an offer of the CRM REST API that this test reads. CRM types are not shared with other modules.
     */
    private record OfferView(long id, UUID claimId, String text, String status, Instant createdAt) {
    }

    private List<InteractionResponse> interactions() throws Exception {
        return list(CRM + "/claims/" + claimId + "/interactions", new TypeReference<>() { });
    }

    private <T> List<T> list(String url, TypeReference<List<T>> type) throws Exception {
        HttpResponse<String> response = send(get(url));
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readValue(response.body(), type);
    }

    /**
     * A read as the adjuster, who may read everything this test reads.
     */
    private static HttpRequest.Builder get(String url) {
        return HttpRequest.newBuilder(URI.create(url)).header("Authorization", DemoUser.DUPONT.authorization());
    }

    private HttpRequest.Builder post(DemoUser user, String url, Object body) throws IOException {
        return HttpRequest.newBuilder(URI.create(url)).header("Authorization", user.authorization()).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return http.send(request.timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.ofString());
    }
}
