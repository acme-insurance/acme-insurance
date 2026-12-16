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
        throw new UnsupportedOperationException("not implemented");
    }

    @Test
    @Order(2)
    void ac2ApprovalReachesPaymentsPricingAndCrmOnce() throws Exception {
        throw new UnsupportedOperationException("not implemented");
    }

    @Test
    @Order(3)
    void ac3RestartingClaimsDoesNotDuplicateAnything() throws Exception {
        throw new UnsupportedOperationException("not implemented");
    }

    @Test
    @Order(4)
    void ac4TheModelNeverReceivedTheMedicalNotes() {
        throw new UnsupportedOperationException("not implemented");
    }
}
