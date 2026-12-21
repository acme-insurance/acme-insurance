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
 * Starts a CRM stub with the answers of the offers screen: the proposed offers, a decision and a refused decision
 * (409). The stub keeps the path, query and body of each call it receives.
 */
public class OfferStubUpstreams implements QuarkusTestResourceLifecycleManager {

    static final long OFFER_ID = 17;
    static final long DECIDED_OFFER_ID = 18;
    static final String OFFERS = "[{\"id\":17,\"claimId\":\"7d3f0c52-1b5e-4a53-9a55-3c9a1f6d2b10\","
            + "\"customerId\":\"marie\",\"text\":\"Hail cover for one year\",\"rationale\":\"Second hail claim\","
            + "\"status\":\"PROPOSED\",\"createdAt\":\"2026-11-02T10:00:00Z\"}]";
    static final String DECIDED = "{\"id\":17,\"status\":\"APPROVED\"}";
    static final String CONFLICT = "{\"error\":\"already decided\"}";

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
                if (path.equals("/offers")) {
                    status = 200;
                    answer = OFFERS;
                } else if (path.equals("/offers/" + OFFER_ID + "/decision")) {
                    status = 200;
                    answer = DECIDED;
                } else if (path.equals("/offers/" + DECIDED_OFFER_ID + "/decision")) {
                    status = 409;
                    answer = CONFLICT;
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
