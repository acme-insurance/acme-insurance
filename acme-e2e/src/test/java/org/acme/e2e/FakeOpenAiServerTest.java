package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.Test;

/**
 * Tests the canned answers of the fake model server, without Docker.
 */
class FakeOpenAiServerTest {

    /**
     * The offer prompt of CRM gets an answer, and the request is recorded.
     */
    @Test
    void theOfferPromptGetsACannedAnswer() throws Exception {
        try (FakeOpenAiServer server = new FakeOpenAiServer()) {
            String prompt = "You write a short retention offer for an insurance customer whose claim was approved";
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + server.port() + "/v1/chat/completions"))
                    .POST(HttpRequest.BodyPublishers.ofString("{\"messages\":[{\"content\":\"" + prompt + "\"}]}")).build();

            HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).contains("rationale");
            assertThat(server.requests()).hasSize(1);
        }
    }

    private static final String PROMPT = "You write a short retention offer for an insurance customer whose claim was approved";

    private static HttpRequest request(FakeOpenAiServer server) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + server.port() + "/v1/chat/completions"))
                .POST(HttpRequest.BodyPublishers.ofString("{\"messages\":[{\"content\":\"" + PROMPT + "\"}]}")).build();
    }

    /**
     * The next requests get HTTP 429, then the answers are normal again.
     */
    @Test
    void refusedRequestsGetStatus429() throws Exception {
        try (FakeOpenAiServer server = new FakeOpenAiServer()) {
            server.refuseNext(2);
            HttpClient client = HttpClient.newHttpClient();

            int first = client.send(request(server), HttpResponse.BodyHandlers.ofString()).statusCode();
            int second = client.send(request(server), HttpResponse.BodyHandlers.ofString()).statusCode();
            int third = client.send(request(server), HttpResponse.BodyHandlers.ofString()).statusCode();

            assertThat(first).isEqualTo(429);
            assertThat(second).isEqualTo(429);
            assertThat(third).isEqualTo(200);
        }
    }

    /**
     * With a delay, requests sent together overlap, and the server reports how many were in progress at most.
     */
    @Test
    void theServerCountsTheRequestsInProgress() throws Exception {
        try (FakeOpenAiServer server = new FakeOpenAiServer()) {
            server.delay(Duration.ofMillis(300));
            HttpClient client = HttpClient.newHttpClient();

            var first = client.sendAsync(request(server), HttpResponse.BodyHandlers.ofString());
            var second = client.sendAsync(request(server), HttpResponse.BodyHandlers.ofString());
            var third = client.sendAsync(request(server), HttpResponse.BodyHandlers.ofString());
            CompletableFuture.allOf(first, second, third).join();

            assertThat(server.maxInFlight()).isBetween(2, 3);
        }
    }

    /**
     * Without a delay and without parallel requests, never more than one request is in progress.
     */
    @Test
    void sequentialRequestsNeverOverlap() throws Exception {
        try (FakeOpenAiServer server = new FakeOpenAiServer()) {
            HttpClient client = HttpClient.newHttpClient();

            client.send(request(server), HttpResponse.BodyHandlers.ofString());
            client.send(request(server), HttpResponse.BodyHandlers.ofString());

            assertThat(server.maxInFlight()).isEqualTo(1);
        }
    }
}
