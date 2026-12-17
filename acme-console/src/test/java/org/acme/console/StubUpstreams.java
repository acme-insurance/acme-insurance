package org.acme.console;

import com.sun.net.httpserver.HttpServer;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Starts one stub HTTP server per target application. A stub answers every path with a JSON body that names the
 * application and the path it received. The path {@code /missing} answers 404 and {@code /slow} answers after 5 seconds.
 */
public class StubUpstreams implements QuarkusTestResourceLifecycleManager {

    private final List<HttpServer> servers = new ArrayList<>();

    @Override
    public Map<String, String> start() {
        return Map.of(
                "acme.console.claims-url", startStub("claims"),
                "acme.console.pricing-url", startStub("pricing"),
                "acme.console.crm-url", startStub("crm"));
    }

    private String startStub(String app) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getRawPath();
                String query = exchange.getRequestURI().getRawQuery();
                if (path.endsWith("/slow")) {
                    try {
                        Thread.sleep(5_000);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                boolean missing = path.endsWith("/missing");
                String body = missing
                        ? "{\"error\":\"not here\"}"
                        : "{\"app\":\"" + app + "\",\"path\":\"" + path + "\",\"query\":\"" + (query == null ? "" : query) + "\"}";
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(missing ? 404 : 200, bytes.length);
                try (var out = exchange.getResponseBody()) {
                    out.write(bytes);
                } catch (IOException ignored) {
                    // the caller gave up (timeout test)
                }
            });
            server.start();
            servers.add(server);
            return "http://localhost:" + server.getAddress().getPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void stop() {
        servers.forEach(server -> server.stop(0));
    }
}
