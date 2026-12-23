package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

/**
 * Runs the demo scripts against a small server whose claim never leaves {@code REGISTERED}, so the first wait never
 * ends. It needs no Compose stack.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DemoTimeoutTest {

    private static final Path DEMO = Path.of("..", "demo").toAbsolutePath().normalize();

    private HttpServer server;

    @BeforeAll
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/claims", exchange -> {
            String body = exchange.getRequestMethod().equals("POST") ? "{\"id\":\"c1\"}" : "{\"status\":\"REGISTERED\"}";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterAll
    void stopServer() {
        server.stop(0);
    }

    @Test
    void ac1CrashFailsAfterTheConfiguredTimeout() throws Exception {
        Result result = run("crash.sh", Map.of("ACME_DEMO_TIMEOUT_SECONDS", "5"));

        assertThat(result.exitCode()).as(result.output()).isNotZero();
        assertThat(result.output()).contains("within 5s");
    }

    @Test
    void ac2BankRejectionFailsAfterTheConfiguredTimeout() throws Exception {
        Result result = run("bank-rejection.sh", Map.of("ACME_DEMO_TIMEOUT_SECONDS", "5"));

        assertThat(result.exitCode()).as(result.output()).isNotZero();
        assertThat(result.output()).contains("within 5s");
    }

    @Test
    void ac3CrashWaitsAtMost120SecondsByDefault(@TempDir Path dir) throws Exception {
        assertThat(run("crash.sh", fastClock(dir)).output()).contains("within 120s");
    }

    @Test
    void ac3BankRejectionWaitsAtMost120SecondsByDefault(@TempDir Path dir) throws Exception {
        assertThat(run("bank-rejection.sh", fastClock(dir)).output()).contains("within 120s");
    }

    /**
     * A bash startup file that replaces {@code sleep} by a function moving the script's clock ahead by 30 seconds, so
     * a wait of 120 seconds ends at once.
     */
    private static Map<String, String> fastClock(Path dir) throws IOException {
        Path file = Files.writeString(dir.resolve("clock.sh"), "sleep() { SECONDS=$((SECONDS + 30)); }\n");
        return Map.of("BASH_ENV", file.toString());
    }

    private Result run(String script, Map<String, String> environment) throws Exception {
        ProcessBuilder builder = new ProcessBuilder("bash", DEMO.resolve(script).toString(), "--no-pause")
                .redirectErrorStream(true);
        Map<String, String> env = builder.environment();
        env.remove("ACME_DEMO_TIMEOUT_SECONDS");
        env.remove("STEP_TIMEOUT");
        env.put("CLAIMS_URL", "http://127.0.0.1:" + server.getAddress().getPort());
        env.putAll(new HashMap<>(environment));
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor(2, TimeUnit.MINUTES)).isTrue();
        return new Result(process.exitValue(), output);
    }

    private record Result(int exitCode, String output) {
    }
}
