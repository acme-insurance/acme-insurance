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
 * Starts one stub per target application, with the answers of the ripple screen: a payment, a loss, an exposure and an
 * interaction of one claim. The stubs keep the path and query of each call they receive.
 */
public class RippleStubUpstreams implements QuarkusTestResourceLifecycleManager {

    static final String CLAIM_ID = "7d3f0c52-1b5e-4a53-9a55-3c9a1f6d2b10";
    static final String PAYMENT = "[{\"amount\":4800.00,\"currency\":\"EUR\",\"recordedAt\":\"2026-01-10T10:00:00Z\","
            + "\"status\":\"PAID\",\"rejectionReason\":null}]";
    static final String LOSS = "[{\"claimId\":\"" + CLAIM_ID + "\",\"amount\":4800.00,\"currency\":\"EUR\","
            + "\"approvedAt\":\"2026-01-10T09:00:00Z\"}]";
    static final String EXPOSURE = "{\"region\":\"FR-69\",\"incidentType\":\"HAIL\",\"losses\":3,\"total\":9600.00}";
    static final String INTERACTION = "[{\"claimId\":\"" + CLAIM_ID + "\",\"outcome\":\"APPROVED\","
            + "\"decidedAt\":\"2026-01-10T09:00:00Z\"}]";

    /**
     * The path and query of every call the stubs received, as {@code path?query}.
     */
    static final List<String> RECEIVED = new CopyOnWriteArrayList<>();

    private final List<HttpServer> servers = new java.util.ArrayList<>();

    @Override
    public Map<String, String> start() {
        return Map.of(
                "acme.console.claims-url", startStub("/claims/" + CLAIM_ID + "/payments", PAYMENT),
                "acme.console.pricing-url", startStub("/exposures/FR-69", EXPOSURE,
                        "/claims/" + CLAIM_ID + "/losses", LOSS),
                "acme.console.crm-url", startStub("/claims/" + CLAIM_ID + "/interactions", INTERACTION));
    }

    private String startStub(String... pathsAndBodies) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getRawPath();
                String query = exchange.getRequestURI().getRawQuery();
                RECEIVED.add(query == null ? path : path + "?" + query);
                String body = null;
                for (int i = 0; i < pathsAndBodies.length; i += 2) {
                    if (pathsAndBodies[i].equals(path)) {
                        body = pathsAndBodies[i + 1];
                    }
                }
                byte[] bytes = (body == null ? "{}" : body).getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(body == null ? 404 : 200, bytes.length);
                try (var out = exchange.getResponseBody()) {
                    out.write(bytes);
                } catch (IOException ignored) {
                    // the caller gave up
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
