package org.acme.console;

import com.sun.net.httpserver.HttpServer;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Starts a Claims stub with the answers of the adjuster screens: the queue, a decision and a refused decision. The
 * stub keeps the path, query and body of each call it receives.
 */
public class AdjusterStubUpstreams implements QuarkusTestResourceLifecycleManager {

    static final String CLAIM_ID = "7d3f0c52-1b5e-4a53-9a55-3c9a1f6d2b10";
    static final String OTHER_CLAIM_ID = "0b8a6f7e-3d2c-4e1f-8a9b-5c4d3e2f1a00";
    static final String REJECTED_CLAIM_ID = "11111111-2222-4333-8444-555555555555";
    static final String QUEUE = "[{\"id\":\"" + CLAIM_ID + "\",\"payableAmount\":4800.00,\"fraudLevel\":\"MEDIUM\","
            + "\"valueTier\":\"HIGH\",\"routingReasons\":[\"BORDERLINE_FRAUD\",\"HIGH_VALUE_CUSTOMER\"]},"
            + "{\"id\":\"" + OTHER_CLAIM_ID + "\",\"payableAmount\":950.50,\"fraudLevel\":\"LOW\","
            + "\"valueTier\":\"LOW\",\"routingReasons\":[]}]";
    static final String DECIDED = "{\"id\":\"" + CLAIM_ID + "\",\"status\":\"APPROVED\",\"reserveAmount\":4800.00}";
    static final String VALIDATION_ERROR = "{\"title\":\"Constraint Violation\",\"violations\":"
            + "[{\"field\":\"decide.request.rationale\",\"message\":\"must not be blank\"}]}";

    /**
     * The calls the stub received, as {@code METHOD path?query body}.
     */
    static final List<String> RECEIVED = new CopyOnWriteArrayList<>();

    private HttpServer server;

    @Override
    public Map<String, String> start() {
        try {
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getRawPath();
                String query = exchange.getRequestURI().getRawQuery();
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                RECEIVED.add(exchange.getRequestMethod() + " " + (query == null ? path : path + "?" + query) + " "
                        + body);
                int status = 404;
                String answer = "{}";
                if (path.equals("/adjuster/claims")) {
                    status = 200;
                    answer = QUEUE;
                } else if (path.equals("/claims/" + CLAIM_ID + "/decision")) {
                    status = 200;
                    answer = DECIDED;
                } else if (path.equals("/claims/" + REJECTED_CLAIM_ID + "/decision")) {
                    status = 400;
                    answer = VALIDATION_ERROR;
                }
                byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                try (var out = exchange.getResponseBody()) {
                    out.write(bytes);
                } catch (IOException ignored) {
                    // the caller gave up
                }
            });
            server.start();
            String url = "http://localhost:" + server.getAddress().getPort();
            return Map.of("acme.console.claims-url", url, "acme.console.pricing-url", url, "acme.console.crm-url", url);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void stop() {
        server.stop(0);
    }
}
