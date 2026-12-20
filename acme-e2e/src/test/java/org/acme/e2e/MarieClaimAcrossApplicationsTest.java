package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
        ComposeStack.down();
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
        HttpResponse<String> created = send(post(CLAIMS + "/claims", registration));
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
        assertThat(send(post(CLAIMS + "/claims/" + claimId + "/decision", decision)).statusCode()).isEqualTo(200);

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
        assertThat(offer.text()).isEqualTo(cannedOffer().text());
        offerId = offer.id();
    }

    @Test
    @Order(4)
    void offerAc2SalesRepApprovalMovesTheOfferOutOfProposed() throws Exception {
        Map<String, Object> decision = Map.of("outcome", "APPROVED", "salesRep", "s.martin",
                "reason", "Marie is a long-standing customer.");
        assertThat(send(post(CRM + "/offers/" + offerId + "/decision", decision)).statusCode()).isEqualTo(200);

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
        return mapper.readValue(send(HttpRequest.newBuilder(URI.create(CLAIMS + "/claims/" + claimId))).body(),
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

    private OfferView cannedOffer() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/canned/offer.json")) {
            return mapper.readValue(new String(in.readAllBytes(), StandardCharsets.UTF_8), OfferView.class);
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
        HttpResponse<String> response = send(HttpRequest.newBuilder(URI.create(url)));
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readValue(response.body(), type);
    }

    private HttpRequest.Builder post(String url, Object body) throws IOException {
        return HttpRequest.newBuilder(URI.create(url)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return http.send(request.timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.ofString());
    }
}
