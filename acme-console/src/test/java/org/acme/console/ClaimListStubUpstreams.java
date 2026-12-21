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
 * Starts a Claims stub that serves the first page of the claim list: two claims. The stub keeps the path and query of
 * each call it receives.
 */
public class ClaimListStubUpstreams implements QuarkusTestResourceLifecycleManager {

    static final String LIST = "[{\"id\":\"7d3f0c52-1b5e-4a53-9a55-3c9a1f6d2b10\",\"policyNumber\":\"POL-0001\","
            + "\"status\":\"AWAITING_ADJUSTER\"},{\"id\":\"0b8a6f7e-3d2c-4e1f-8a9b-5c4d3e2f1a00\","
            + "\"policyNumber\":\"POL-0002\",\"status\":\"PAID\"}]";

    /**
     * The calls the stub received, as {@code path?query}.
     */
    static final List<String> RECEIVED = new CopyOnWriteArrayList<>();

    private HttpServer server;

    @Override
    public Map<String, String> start() {
        try {
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/claims", exchange -> {
                String query = exchange.getRequestURI().getRawQuery();
                RECEIVED.add(exchange.getRequestURI().getRawPath() + (query == null ? "" : "?" + query));
                byte[] bytes = LIST.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (var out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            });
            server.start();
            return Map.of("acme.console.claims-url", "http://localhost:" + server.getAddress().getPort());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void stop() {
        server.stop(0);
    }
}
