package org.acme.claims.llm;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.ObjectMapper;

/**
 * A local HTTP server that answers like the OpenAI chat completions API and records the request bodies. Shared by the
 * tests that look at what the application sends to OpenAI.
 */
public final class OpenAiRecorder {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final HttpServer server;

    private final List<String> bodies = new CopyOnWriteArrayList<>();

    private volatile String answer = "{}";

    private volatile int status = 200;

    /**
     * Starts the server.
     *
     * @param port the port to listen on
     */
    public OpenAiRecorder(int port) {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/v1/chat/completions", exchange -> {
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] response = MAPPER.writeValueAsString(java.util.Map.of("id", "chatcmpl-1", "object",
                    "chat.completion", "model", "gpt-4o-mini", "choices", List.of(java.util.Map.of("index", 0,
                            "finish_reason", "stop", "message", java.util.Map.of("role", "assistant", "content",
                                    answer))))).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
    }

    /**
     * Sets the content of the next answers.
     *
     * @param content the text the model answers
     */
    public void answerWith(String content) {
        answer = content;
    }

    /**
     * Makes the next answers use an HTTP status.
     *
     * @param httpStatus the status, 500 for a server error
     */
    public void answerWithStatus(int httpStatus) {
        status = httpStatus;
    }

    /**
     * Returns the request bodies received.
     *
     * @return the bodies, in arrival order
     */
    public List<String> bodies() {
        return bodies;
    }

    /**
     * Stops the server.
     */
    public void stop() {
        server.stop(0);
    }
}
