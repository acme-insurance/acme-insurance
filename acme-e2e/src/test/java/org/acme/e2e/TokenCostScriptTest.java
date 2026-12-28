package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

/**
 * Runs {@code demo/token-cost.sh} against small local servers that answer {@code GET /usage/tokens}. It needs bash
 * and jq, and no Compose stack.
 */
class TokenCostScriptTest {

    private static final Path SCRIPT = Path.of("..", "demo", "token-cost.sh").toAbsolutePath().normalize();

    /**
     * Without price options, each line shows the {@code costEur} of the endpoint and the total sums them.
     */
    @Test
    void ac1EachLineShowsTheEndpointCostAndTheTotalSumsThem() throws Exception {
        Result result = run(
                "[{\"agent\":\"FraudAgent\",\"model\":\"gpt-4o-mini\",\"calls\":2,\"inputTokens\":2000,\"outputTokens\":1000,"
                        + "\"callsWithoutUsage\":0,\"costEur\":0.10}]",
                "[{\"agent\":\"RiskAgent\",\"model\":\"gpt-4o-mini\",\"calls\":1,\"inputTokens\":1000,\"outputTokens\":500,"
                        + "\"callsWithoutUsage\":0,\"costEur\":0.25}]",
                "[]");

        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(fields(result, "Claims")).endsWith("0.100000");
        assertThat(fields(result, "Pricing")).endsWith("0.250000");
        assertThat(fields(result, "Total")).containsExactly("Total", "3", "3000", "1500", "0", "0.350000");
    }

    /**
     * A row without {@code costEur} shows a dash and the total skips it.
     */
    @Test
    void ac2ANullCostShowsADashAndTheTotalSkipsIt() throws Exception {
        Result result = run(
                "[{\"agent\":\"FraudAgent\",\"model\":\"gpt-4o-mini\",\"calls\":2,\"inputTokens\":2000,\"outputTokens\":1000,"
                        + "\"callsWithoutUsage\":0,\"costEur\":0.10},"
                        + "{\"agent\":\"DamageAgent\",\"model\":\"unknown\",\"calls\":1,\"inputTokens\":10,\"outputTokens\":5,"
                        + "\"callsWithoutUsage\":0,\"costEur\":null}]",
                "[]", "[]");

        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(fields(result, "Claims", "DamageAgent")).endsWith("-");
        assertThat(fields(result, "Total")).containsExactly("Total", "3", "2010", "1005", "0", "0.100000");
    }

    /**
     * The price options are gone: each one ends with code 2 and the usage.
     */
    @Test
    void ac3ThePriceOptionsEndWithCode2AndTheUsage() throws Exception {
        for (List<String> options : List.of(List.of("--input-price", "1"), List.of("--output-price", "2"),
                List.of("--input-price", "1", "--output-price", "2"))) {
            Result result = run("[]", "[]", "[]", options.toArray(String[]::new));

            assertThat(result.exitCode()).as(options.toString()).isEqualTo(2);
            assertThat(result.output()).contains("Usage:");
        }
    }

    /**
     * Small costs keep their decimals, and the total is the sum of the printed values with the same decimals.
     */
    @Test
    void ac2TheTotalIsTheSumOfThePrintedCostsWithTheSameDecimals() throws Exception {
        Result result = run(
                "[{\"agent\":\"FraudAgent\",\"model\":\"gpt-4o-mini\",\"calls\":1,\"inputTokens\":1000,\"outputTokens\":500,"
                        + "\"callsWithoutUsage\":0,\"costEur\":0.000450},"
                        + "{\"agent\":\"DamageAgent\",\"model\":\"gpt-4o-mini\",\"calls\":1,\"inputTokens\":10,\"outputTokens\":5,"
                        + "\"callsWithoutUsage\":0,\"costEur\":0.000020}]",
                "[{\"agent\":\"RiskAgent\",\"model\":\"gpt-4o-mini\",\"calls\":1,\"inputTokens\":1000,\"outputTokens\":500,"
                        + "\"callsWithoutUsage\":0,\"costEur\":0.000450}]",
                "[]");

        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(fields(result, "Claims", "FraudAgent")).endsWith("0.000450");
        assertThat(fields(result, "Claims", "DamageAgent")).endsWith("0.000020");
        assertThat(fields(result, "Pricing")).endsWith("0.000450");
        assertThat(fields(result, "Total")).endsWith("0.000920");
    }

    private static List<String> fields(Result result, String... startsWith) {
        String line = result.output().lines()
                .filter(l -> l.startsWith(startsWith[0]) && (startsWith.length < 2 || l.contains(startsWith[1])))
                .findFirst().orElseThrow(() -> new AssertionError(result.output()));
        return List.of(line.trim().split("\\s+"));
    }

    private static Result run(String claims, String pricing, String crm, String... arguments) throws Exception {
        HttpServer claimsServer = serve(claims);
        HttpServer pricingServer = serve(pricing);
        HttpServer crmServer = serve(crm);
        try {
            List<String> command = new java.util.ArrayList<>(List.of("bash", SCRIPT.toString()));
            command.addAll(List.of(arguments));
            ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
            Map<String, String> environment = builder.environment();
            environment.put("CLAIMS_URL", url(claimsServer));
            environment.put("PRICING_URL", url(pricingServer));
            environment.put("CRM_URL", url(crmServer));
            Process process = builder.start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(process.waitFor(60, TimeUnit.SECONDS)).isTrue();
            return new Result(process.exitValue(), output);
        } finally {
            claimsServer.stop(0);
            pricingServer.stop(0);
            crmServer.stop(0);
        }
    }

    private static HttpServer serve(String body) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/usage/tokens", exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return server;
    }

    private static String url(HttpServer server) {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private record Result(int exitCode, String output) {
    }
}
