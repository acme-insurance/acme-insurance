package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Runs {@code demo/regulator.sh} against a small Claims server with three summary pages, to check which pages the
 * script reads. It needs no Compose stack.
 */
class RegulatorPagingTest {

    private static final Path SCRIPT = Path.of("..", "demo", "regulator.sh").toAbsolutePath().normalize();

    private HttpServer server;
    private final List<String> decidedPages = new CopyOnWriteArrayList<>();
    private final List<String> auditedClaims = new CopyOnWriteArrayList<>();
    private int adjusterPage;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/claims/decided", this::decided);
        server.createContext("/claims", this::audit);
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void ac1NoAdjusterDecisionReadsOnlyThePageZero() throws Exception {
        adjusterPage = -1;

        ScriptResult result = run();

        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(decidedPages).containsExactly("0");
        assertThat(auditedClaims).containsExactly("claim-0-0");
    }

    @Test
    void ac2AnAdjusterDecisionOnALaterPageIsExplained() throws Exception {
        adjusterPage = 2;

        ScriptResult result = run();

        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(auditedClaims).containsExactly("claim-2-1");
    }

    private void decided(HttpExchange exchange) throws IOException {
        String page = exchange.getRequestURI().getQuery().replaceAll(".*page=(\\d+).*", "$1");
        decidedPages.add(page);
        int index = Integer.parseInt(page);
        String ids = index > 2 ? "" : "\"claim-" + index + "-0\",\"claim-" + index + "-1\"";
        String adjusterIds = index == adjusterPage ? "\"claim-" + index + "-1\"" : "";
        reply(exchange, 200, """
                {"decidedClaims":6,"approvedClaims":6,"rejectedClaims":0,"approvedAmount":10,"paidAmount":10,
                 "claimsPerFraudLevel":{},"claimsWithRoutingReasons":0,"claimsPerRoutingReason":{},
                 "automaticDecisions":%d,"adjusterDecisions":%d,"claimIds":[%s],"adjusterClaimIds":[%s]}
                """.formatted(adjusterPage < 0 ? 6 : 5, adjusterPage < 0 ? 0 : 1, ids, adjusterIds));
    }

    private void audit(HttpExchange exchange) throws IOException {
        String[] path = exchange.getRequestURI().getPath().split("/");
        auditedClaims.add(path[2]);
        reply(exchange, 200, """
                [{"action":"decision","actor":"system","details":"{\\"outcome\\":\\"APPROVED\\",\\"rationale\\":\\"ok\\"}"}]
                """);
    }

    private void reply(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private ScriptResult run() throws Exception {
        ProcessBuilder builder = new ProcessBuilder("bash", SCRIPT.toString(), "Garage").redirectErrorStream(true);
        builder.environment().put("CLAIMS_URL", "http://127.0.0.1:" + server.getAddress().getPort());
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor(1, TimeUnit.MINUTES)).isTrue();
        return new ScriptResult(process.exitValue(), output);
    }

    /**
     * The exit code of the script and its output, standard error included.
     */
    private record ScriptResult(int exitCode, String output) {
    }
}
