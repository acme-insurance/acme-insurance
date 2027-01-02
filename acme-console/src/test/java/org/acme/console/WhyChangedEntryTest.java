package org.acme.console;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Runs {@code demo/why.sh} against a stub of the audit trail and checks the warning on changed entries.
 */
class WhyChangedEntryTest {

    private static final String WARNING = "Warning: this entry changed after it was recorded.";

    private static final String ROUTING = """
            {"actor":"ClaimRouter","action":"routing","details":"{\\"status\\":\\"ASSESSED\\",\\"reasons\\":[\\"fine\\"]}","recordedAt":"2027-01-01T10:00:00Z","onBehalfOf":null,"workload":null,"changed":false}""";

    private static String decision(boolean changed) {
        return """
                {"actor":"dupont","action":"decision","details":"{\\"outcome\\":\\"APPROVED\\",\\"amount\\":4800.00,\\"rationale\\":\\"ok\\"}","recordedAt":"2027-01-01T10:00:05Z","onBehalfOf":null,"workload":null,"changed":%s}"""
                .formatted(changed);
    }

    private static final String TRAIL_DECISION_CHANGED = "[" + ROUTING + "," + decision(true) + "]";

    private static final String TRAIL_OTHER_CHANGED = "[" + ROUTING + ","
            + """
            {"actor":"Payer","action":"payment","details":"{}","recordedAt":"2027-01-01T10:00:06Z","onBehalfOf":null,"workload":null,"changed":true}"""
            + "," + decision(false) + "]";

    private static final String TRAIL_CLEAN = "[" + ROUTING + "," + decision(false) + "]";

    private static HttpServer server;

    @BeforeAll
    static void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serve("/claims/1/audit", TRAIL_DECISION_CHANGED);
        serve("/claims/2/audit", TRAIL_OTHER_CHANGED);
        serve("/claims/3/audit", TRAIL_CLEAN);
        server.start();
    }

    private static void serve(String path, String trail) {
        server.createContext(path, exchange -> {
            byte[] body = trail.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
    }

    @AfterAll
    static void stop() {
        server.stop(0);
    }

    private String why(String claim) throws Exception {
        Path script = Path.of("..", "demo", "why.sh").toAbsolutePath().normalize();
        ProcessBuilder builder = new ProcessBuilder("bash", script.toString(), claim).redirectErrorStream(true);
        builder.environment().put("CLAIMS_URL", "http://127.0.0.1:" + server.getAddress().getPort());
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor(30, TimeUnit.SECONDS)).isTrue();
        assertThat(process.exitValue()).as(output).isZero();
        return output;
    }

    @Test
    void ac1ChangedDecisionIsFollowedByTheWarning() throws Exception {
        assertThat(why("1")).contains("  rationale: ok\n" + WARNING + "\n");
    }

    @Test
    void ac2ChangedEntryOfAnotherActionNamesActorAndAction() throws Exception {
        String output = why("2");

        assertThat(output).contains(WARNING + "\n");
        assertThat(output).contains("Payer").contains("payment");
    }

    @Test
    void ac3ChangedEntryStillPrintsTheWholeExplanation() throws Exception {
        String output = why("1");

        assertThat(output).contains("  status: ASSESSED\n");
        assertThat(output).contains("  dupont: APPROVED, amount 4800.00\n");
    }

    @Test
    void ac4NoChangedEntryPrintsNoWarning() throws Exception {
        assertThat(why("3")).doesNotContain("Warning").endsWith("  rationale: ok\n");
    }
}
