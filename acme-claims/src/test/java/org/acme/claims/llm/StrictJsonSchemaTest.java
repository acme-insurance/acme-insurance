package org.acme.claims.llm;

import org.acme.llm.StubChatModel;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.util.Map;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.acme.api.claims.IncidentType;
import org.acme.claims.fraud.FraudCase;
import org.acme.claims.fraud.FraudScorer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The application sends the JSON schema of an agent answer to OpenAI as strict, so OpenAI enforces it. The model is a
 * local server that records the request.
 */
@QuarkusTest
@TestProfile(StrictJsonSchemaTest.RealModelClient.class)
class StrictJsonSchemaTest {

    /**
     * Carries the port from the profile to the test: they may be loaded by different class loaders.
     */
    private static final String PORT_PROPERTY = "acme.test.openai-port";

    /**
     * Removes the stub chat model, so the OpenAI client of the extension sends the requests to the local server.
     */
    public static class RealModelClient implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {
            if (System.getProperty(PORT_PROPERTY) == null) {
                try (ServerSocket socket = new ServerSocket(0)) {
                    System.setProperty(PORT_PROPERTY, Integer.toString(socket.getLocalPort()));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            return Map.of("quarkus.arc.exclude-types", "org.acme.llm.StubChatModel",
                    "quarkus.langchain4j.openai.base-url", "http://127.0.0.1:" + System.getProperty(PORT_PROPERTY) + "/v1/");
        }
    }

    private static final String ANSWER = "{\"level\":\"LOW\",\"signals\":[],\"rationale\":\"Nothing stands out.\"}";

    private static final FraudCase CASE = new FraudCase(IncidentType.HAIL, LocalDate.of(2026, 11, 20),
            new BigDecimal("5100.00"), 21, true, true, 0, 0, false, false);

    @Inject
    FraudScorer scorer;

    @Inject
    ObjectMapper mapper;

    private static OpenAiRecorder openAi;

    @BeforeAll
    static void startServer() {
        openAi = new OpenAiRecorder(Integer.getInteger(PORT_PROPERTY));
    }

    @AfterAll
    static void stopServer() {
        openAi.stop();
    }

    @Test
    void ac1TheJsonSchemaOfTheRequestIsStrict() {
        openAi.answerWith(ANSWER);

        scorer.score(java.util.UUID.randomUUID(), CASE);

        assertThat(openAi.bodies()).isNotEmpty();
        JsonNode schema = mapper.readTree(openAi.bodies().getFirst()).path("response_format")
                .path("json_schema");
        assertThat(schema.path("strict").asBoolean(false)).isTrue();
    }
}
