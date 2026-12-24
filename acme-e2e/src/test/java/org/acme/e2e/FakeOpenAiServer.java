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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import tools.jackson.databind.ObjectMapper;

/**
 * A local HTTP server that answers like the OpenAI chat completions API. It picks one of the six canned answers from
 * the prompt and records every request body.
 *
 * <p>The answers in {@code src/test/resources/canned} must match the ones in {@code MarieHailClaimEndToEndTest} in
 * {@code acme-claims}.
 */
final class FakeOpenAiServer implements AutoCloseable {

    /**
     * The input tokens the fake usage of every answer reports.
     */
    static final int INPUT_TOKENS = 1_000;
    /**
     * The output tokens the fake usage of every answer reports.
     */
    static final int OUTPUT_TOKENS = 500;

    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpServer server;
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final AtomicInteger refusals = new AtomicInteger();
    private final AtomicInteger inFlight = new AtomicInteger();
    private final AtomicInteger maxInFlight = new AtomicInteger();
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private volatile Duration delay = Duration.ZERO;

    FakeOpenAiServer() {
        try {
            server = HttpServer.create(new InetSocketAddress(0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        // One thread per request, so that requests in progress overlap.
        server.setExecutor(executor);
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
        this.delay = delay;
    }

    /**
     * Refuses the next {@code count} requests with HTTP 429.
     */
    void refuseNext(int count) {
        refusals.set(count);
    }

    /**
     * Returns the highest number of requests that were in progress at the same time.
     */
    int maxInFlight() {
        return maxInFlight.get();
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
        executor.shutdownNow();
    }

    private void answer(HttpExchange exchange) throws IOException {
        int current = inFlight.incrementAndGet();
        maxInFlight.accumulateAndGet(current, Math::max);
        try (exchange) {
            String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(request);
            pause();
            if (refusals.getAndUpdate(left -> Math.max(0, left - 1)) > 0) {
                byte[] body = "{\"error\":{\"message\":\"Rate limit reached\",\"type\":\"rate_limit_exceeded\"}}"
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(429, body.length);
                exchange.getResponseBody().write(body);
                return;
            }
            String content = canned(request);
            Map<String, Object> completion = Map.of(
                    "id", "chatcmpl-fake",
                    "object", "chat.completion",
                    "created", 0,
                    "model", "gpt-4o-mini",
                    "choices", List.of(Map.of("index", 0, "finish_reason", "stop",
                            "message", Map.of("role", "assistant", "content", content))),
                    "usage", Map.of("prompt_tokens", INPUT_TOKENS, "completion_tokens", OUTPUT_TOKENS,
                            "total_tokens", INPUT_TOKENS + OUTPUT_TOKENS));
            byte[] body = mapper.writeValueAsBytes(completion);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        } finally {
            inFlight.decrementAndGet();
        }
    }

    private void pause() {
        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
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
        if (request.contains("rate the risk of an insurance policy")) {
            return resource("risk");
        }
        throw new IllegalStateException("Unexpected prompt");
    }

    private static String resource(String name) throws IOException {
        try (InputStream in = FakeOpenAiServer.class.getResourceAsStream("/canned/" + name + ".json")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
