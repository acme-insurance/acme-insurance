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
 * Starts a Claims stub that answers {@code POST /claims} with 201 and a claim id, and keeps the bodies it received.
 */
public class ClaimsRegistrationStub implements QuarkusTestResourceLifecycleManager {

    static final String CLAIM_ID = "7d3f0c52-1b5e-4a53-9a55-3c9a1f6d2b10";

    /**
     * The body of every {@code POST /claims} the stub received.
     */
    static final List<String> RECEIVED = new CopyOnWriteArrayList<>();

    /**
     * Forgets the bodies received so far.
     */
    static void reset() {
        throw new UnsupportedOperationException();
    }

    private HttpServer server;

    @Override
    public Map<String, String> start() {
        try {
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/claims", exchange -> {
                RECEIVED.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                byte[] bytes = ("{\"id\":\"" + CLAIM_ID + "\"}").getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(201, bytes.length);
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
