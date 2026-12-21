package org.acme.e2e;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import tools.jackson.databind.ObjectMapper;

/**
 * A local HTTP server that answers like the OpenAI chat completions API. It picks one of the five canned answers from
 * the prompt and records every request body.
 *
 * <p>The answers in {@code src/test/resources/canned} must match the ones in {@code MarieHailClaimEndToEndTest} in
 * {@code acme-claims}.
 */
final class FakeOpenAiServer implements AutoCloseable {

    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpServer server;
    private final List<String> requests = new CopyOnWriteArrayList<>();

    FakeOpenAiServer() {
        try {
            server = HttpServer.create(new InetSocketAddress(0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/v1/chat/completions", this::answer);
        server.start();
    }

    int port() {
        return server.getAddress().getPort();
    }

    /**
     * Makes every answer wait this long. Zero by default.
     */
    void delay(Duration delay) {
        throw new UnsupportedOperationException();
    }

    /**
     * Refuses the next {@code count} requests with HTTP 429.
     */
    void refuseNext(int count) {
        throw new UnsupportedOperationException();
    }

    /**
     * Returns the highest number of requests that were in progress at the same time.
     */
    int maxInFlight() {
        throw new UnsupportedOperationException();
    }

    /**
     * Returns the bodies of the requests received so far.
     */
    List<String> requests() {
        return requests;
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void answer(HttpExchange exchange) throws IOException {
        try (exchange) {
            String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(request);
            String content = canned(request);
            Map<String, Object> completion = Map.of(
                    "id", "chatcmpl-fake",
                    "object", "chat.completion",
                    "created", 0,
                    "model", "gpt-4o-mini",
                    "choices", List.of(Map.of("index", 0, "finish_reason", "stop",
                            "message", Map.of("role", "assistant", "content", content))),
                    "usage", Map.of("prompt_tokens", 1, "completion_tokens", 1, "total_tokens", 2));
            byte[] body = mapper.writeValueAsBytes(completion);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    private static String canned(String request) throws IOException {
        if (request.contains("Extract the data of the garage estimate")) {
            return resource("estimate");
        }
        if (request.contains("attached photos")) {
            return resource("damage");
        }
        if (request.contains("score how suspicious")) {
            return resource("fraud");
        }
        if (request.contains("what a customer is worth")) {
            return resource("customer");
        }
        if (request.contains("retention offer")) {
            return resource("offer");
        }
        throw new IllegalStateException("Unexpected prompt");
    }

    private static String resource(String name) throws IOException {
        try (InputStream in = FakeOpenAiServer.class.getResourceAsStream("/canned/" + name + ".json")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
