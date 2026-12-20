package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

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
}
