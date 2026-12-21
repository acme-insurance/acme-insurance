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
 * Starts a Claims stub with the answers of the IBAN correction: an accepted IBAN (202), a refused IBAN (400) and a
 * claim whose payment is not rejected (409). The stub keeps the method, path and body of each call it receives.
 */
public class IbanStubUpstreams implements QuarkusTestResourceLifecycleManager {

    static final String CLAIM_ID = "7d3f0c52-1b5e-4a53-9a55-3c9a1f6d2b10";
    static final String REFUSED_CLAIM_ID = "11111111-2222-4333-8444-555555555555";
    static final String PAID_CLAIM_ID = "99999999-2222-4333-8444-555555555555";
    static final String ACCEPTED = "{\"id\":\"" + CLAIM_ID + "\",\"status\":\"APPROVED\"}";
    static final String NOT_VALID = "{\"title\":\"Bad Request\",\"detail\":\"The IBAN is not valid\"}";
    static final String NOT_REJECTED = "{\"title\":\"Conflict\",\"detail\":\"The payment of the claim is not rejected\"}";

    /**
     * The calls the stub received, as {@code METHOD path body}.
     */
    static final List<String> RECEIVED = new CopyOnWriteArrayList<>();

    private HttpServer server;

    @Override
    public Map<String, String> start() {
        try {
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getRawPath();
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                RECEIVED.add(exchange.getRequestMethod() + " " + path + " " + body);
                int status = 404;
                String answer = "{}";
                if (path.equals("/claims/" + CLAIM_ID + "/payment/iban")) {
                    status = 202;
                    answer = ACCEPTED;
                } else if (path.equals("/claims/" + REFUSED_CLAIM_ID + "/payment/iban")) {
                    status = 400;
                    answer = NOT_VALID;
                } else if (path.equals("/claims/" + PAID_CLAIM_ID + "/payment/iban")) {
                    status = 409;
                    answer = NOT_REJECTED;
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
