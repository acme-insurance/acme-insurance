package org.acme.e2e;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A local HTTP server that answers like the OpenAI chat completions API. It picks one of the four canned answers from
 * the prompt and records every request body.
 *
 * <p>The answers in {@code src/test/resources/canned} must match the ones in {@code MarieHailClaimEndToEndTest} in
 * {@code acme-claims}.
 */
final class FakeOpenAiServer implements AutoCloseable {

    private final HttpServer server;
    private final List<String> requests = new CopyOnWriteArrayList<>();

    FakeOpenAiServer() {
        throw new UnsupportedOperationException("not implemented");
    }

    int port() {
        throw new UnsupportedOperationException("not implemented");
    }

    /**
     * Returns the bodies of the requests received so far.
     */
    List<String> requests() {
        return requests;
    }

    @Override
    public void close() {
        throw new UnsupportedOperationException("not implemented");
    }
}
