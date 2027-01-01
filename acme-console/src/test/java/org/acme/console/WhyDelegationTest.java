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
 * Runs {@code demo/why.sh} against a stub of the audit trail and checks who each line says it was done for.
 */
class WhyDelegationTest {

    private static final String TRAIL = """
            [
              {"actor":"ClaimRouter","action":"routing","details":"{\\"status\\":\\"ASSESSED\\",\\"reasons\\":[\\"fine\\"]}","recordedAt":"2027-01-01T10:00:00Z","onBehalfOf":"marie","workload":"acme-claims","changed":false},
              {"actor":"FraudAgent","action":"agent-call","details":"{\\"model\\":\\"m\\",\\"promptVersion\\":\\"1\\"}","recordedAt":"2027-01-01T10:00:01Z","onBehalfOf":"marie","workload":"acme-claims","changed":false},
              {"actor":"DamageAgent","action":"agent-call","details":"{\\"model\\":\\"m\\",\\"promptVersion\\":\\"1\\"}","recordedAt":"2027-01-01T10:00:02Z","onBehalfOf":null,"workload":"acme-claims","changed":false},
              {"actor":"OldAgent","action":"agent-call","details":"{\\"model\\":\\"m\\",\\"promptVersion\\":\\"1\\"}","recordedAt":"2027-01-01T10:00:03Z","onBehalfOf":null,"workload":null,"changed":false},
              {"actor":"CoverageChecker","action":"coverage","details":"{\\"covered\\":true,\\"payableAmount\\":1,\\"deductible\\":0,\\"rationale\\":\\"r\\"}","recordedAt":"2027-01-01T10:00:04Z","onBehalfOf":"marie","workload":"acme-claims","changed":false},
              {"actor":"dupont","action":"decision","details":"{\\"outcome\\":\\"APPROVED\\",\\"amount\\":1,\\"rationale\\":\\"ok\\"}","recordedAt":"2027-01-01T10:00:05Z","onBehalfOf":"dupont","workload":"acme-claims","changed":false}
            ]
            """;

    private static HttpServer server;

    @BeforeAll
    static void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/claims/7/audit", exchange -> {
            byte[] body = TRAIL.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterAll
    static void stop() {
        server.stop(0);
    }

    private String why() throws Exception {
        Path script = Path.of("..", "demo", "why.sh").toAbsolutePath().normalize();
        ProcessBuilder builder = new ProcessBuilder("bash", script.toString(), "7").redirectErrorStream(true);
        builder.environment().put("CLAIMS_URL", "http://127.0.0.1:" + server.getAddress().getPort());
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor(30, TimeUnit.SECONDS)).isTrue();
        assertThat(process.exitValue()).as(output).isZero();
        return output;
    }

    @Test
    void ac1AnAgentCallAndTheDecisionEndWithThePersonAndTheWorkload() throws Exception {
        String output = why();

        assertThat(output).contains("  FraudAgent: model m, prompt version 1 for marie, by acme-claims\n");
        assertThat(output).contains("  dupont: APPROVED, amount 1 for dupont, by acme-claims\n");
    }

    @Test
    void ac2AnEntryWithoutPersonEndsWithTheWorkload() throws Exception {
        assertThat(why()).contains("  DamageAgent: model m, prompt version 1 by acme-claims\n");
    }

    @Test
    void ac3AnEntryWithoutWorkloadIsUnchanged() throws Exception {
        assertThat(why()).contains("  OldAgent: model m, prompt version 1\n");
    }

    @Test
    void routingAndCoverageLinesAreUnchanged() throws Exception {
        String output = why();

        assertThat(output).contains("  status: ASSESSED\n");
        assertThat(output).contains("  covered: true, payable amount: 1, deductible: 0\n");
    }
}
