package org.acme.console;

import com.sun.net.httpserver.HttpServer;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Starts one stub per target application. A stub records the path and the {@code Authorization} header of each call. The
 * path {@code /forbidden} answers 403 with {@link #FORBIDDEN_BODY}.
 */
public class AuthStubUpstreams implements QuarkusTestResourceLifecycleManager {

    /**
     * The body of the 403 answer.
     */
    public static final String FORBIDDEN_BODY = "{\"error\":\"role missing\"}";

    /**
     * The calls received, as {@code <path> <Authorization header or "none">}.
     */
    public static final List<String> RECEIVED = new CopyOnWriteArrayList<>();

    private final List<HttpServer> servers = new ArrayList<>();

    @Override
    public Map<String, String> start() {
        return Map.of(
                "acme.console.claims-url", startStub(),
                "acme.console.pricing-url", startStub(),
                "acme.console.crm-url", startStub());
    }

    private String startStub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getRawPath();
                String auth = exchange.getRequestHeaders().getFirst("Authorization");
                RECEIVED.add(path + " " + (auth == null ? "none" : auth));
                boolean forbidden = path.endsWith("/forbidden");
                byte[] bytes = (forbidden ? FORBIDDEN_BODY : "{}").getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(forbidden ? 403 : 200, bytes.length);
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
