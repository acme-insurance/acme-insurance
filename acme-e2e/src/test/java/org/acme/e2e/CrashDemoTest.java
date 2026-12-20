package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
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
 * Runs {@code demo/crash.sh --no-pause} on the Compose stack, with the fake model server. The script kills Claims
 * right after the approval. The tests run in order: the second one reads the state the script left.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class CrashDemoTest {

    private static final String CLAIMS = "http://localhost:8080";
    private static final String PRICING = "http://localhost:8085";
    private static final String CRM = "http://localhost:8090";

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();
    private FakeOpenAiServer model;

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
    void ac1TheScriptEndsWithExitCodeZeroAndTheClaimIsPaid() throws Exception {
        ComposeStack.run(Duration.ofMinutes(10), Map.of(), List.of("bash", "demo/crash.sh", "--no-pause"));

        List<ClaimResponse> paid = list(CLAIMS + "/claims?status=PAID", new TypeReference<>() { });
        assertThat(paid).hasSize(1);
        assertThat(paid.getFirst().status()).isEqualTo(ClaimStatus.PAID);
    }

    @Test
    @Order(2)
    void ac2TheClaimHasOnePaymentOneLossAndOneInteraction() throws Exception {
        String claimId = list(CLAIMS + "/claims?status=PAID", new TypeReference<List<ClaimResponse>>() { })
                .getFirst().id().toString();

        List<PaymentResponse> payments = list(CLAIMS + "/claims/" + claimId + "/payments", new TypeReference<>() { });
        assertThat(payments).hasSize(1);
        assertThat(payments.getFirst().amount()).isEqualByComparingTo(new BigDecimal("4800.00"));
        assertThat(payments.getFirst().currency()).isEqualTo("EUR");
        List<LossResponse> losses = list(PRICING + "/claims/" + claimId + "/losses", new TypeReference<>() { });
        assertThat(losses).hasSize(1);
        assertThat(losses.getFirst().amount()).isEqualByComparingTo(new BigDecimal("4800.00"));
        assertThat(list(CRM + "/claims/" + claimId + "/interactions", new TypeReference<List<InteractionResponse>>() { }))
                .hasSize(1);
    }

    private <T> List<T> list(String url, TypeReference<List<T>> type) throws IOException, InterruptedException {
        HttpResponse<String> response = http.send(
                HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readValue(response.body(), type);
    }
}
