package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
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

import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.PaymentResponse;
import org.acme.api.claims.PaymentStatus;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Runs {@code demo/bank-rejection.sh --no-pause} on the Compose stack, with the fake model server. Each test starts
 * its own stack, because the rejected policies are set when the stack starts.
 */
class BankRejectionDemoTest {

    private static final String CLAIMS = "http://localhost:8080";
    private static final String VARIABLE = "ACME_PAYMENTS_FAKE_INVALID_IBAN_POLICIES";

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void ac1TheRejectedPaymentIsMadeAgainAndTheClaimIsPaidOnce() throws Exception {
        try (FakeOpenAiServer model = new FakeOpenAiServer()) {
            try {
                ComposeStack.up(modelUrl(model), Map.of(VARIABLE, "CAR-2024-0042"));

                ScriptResult result = script();

                assertThat(result.exitCode()).as(result.output()).isZero();
                List<ClaimResponse> paid = list(CLAIMS + "/claims?status=PAID", new TypeReference<>() { });
                assertThat(paid).hasSize(1);
                assertThat(paid.getFirst().status()).isEqualTo(ClaimStatus.PAID);
                List<PaymentResponse> payments = list(CLAIMS + "/claims/" + paid.getFirst().id() + "/payments",
                        new TypeReference<>() { });
                // The bank's second answer replaces the rejection: Claims keeps one payment row per claim.
                assertThat(payments).hasSize(1);
                PaymentResponse payment = payments.getFirst();
                assertThat(payment.amount()).isEqualByComparingTo(new BigDecimal("4800.00"));
                assertThat(payment.currency()).isEqualTo("EUR");
                assertThat(payment.status()).isEqualTo(PaymentStatus.PAID);
                assertThat(payment.rejectionReason()).isNull();
            } finally {
                ComposeStack.down(getClass());
            }
        }
    }

    @Test
    void ac2WithoutTheVariableTheScriptFailsAndNamesIt() throws Exception {
        try (FakeOpenAiServer model = new FakeOpenAiServer()) {
            try {
                ComposeStack.up(modelUrl(model));

                ScriptResult result = script();

                assertThat(result.exitCode()).isNotZero();
                assertThat(result.output()).contains(VARIABLE, "CAR-2024-0042");
            } finally {
                ComposeStack.down(getClass());
            }
        }
    }

    private static String modelUrl(FakeOpenAiServer model) {
        return "http://host.docker.internal:" + model.port() + "/v1/";
    }

    private ScriptResult script() throws Exception {
        Path script = Path.of("..", "demo", "bank-rejection.sh").toAbsolutePath().normalize();
        Process process = new ProcessBuilder("bash", script.toString(), "--no-pause").redirectErrorStream(true).start();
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
