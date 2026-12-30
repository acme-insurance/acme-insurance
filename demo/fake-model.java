///usr/bin/env jbang "$0" "$@" ; exit $?
//JAVA 25
//DEPS io.quarkus.platform:quarkus-bom:4.0.1@pom
//DEPS io.quarkus:quarkus-rest-jackson
//Q:CONFIG quarkus.http.port=9999
//FILES canned/=../acme-e2e/src/test/resources/canned/*

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import io.smallrye.common.annotation.RunOnVirtualThread;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Settings of the fake model server.
 */
@ConfigMapping(prefix = "fake.model")
interface FakeModelConfig {

    /**
     * How long each answer waits, as an ISO-8601 duration such as {@code PT1S}.
     */
    @WithDefault("PT0S")
    Duration delay();
}

/**
 * A fake OpenAI server for rehearsing the demo without a key. It answers {@code POST /v1/chat/completions} with the
 * canned answers of {@code acme-e2e}, picked from the prompt text like {@code FakeOpenAiServer} does. Start it with
 * {@code jbang demo/fake-model.java}. The port is {@code quarkus.http.port} (9999) and the delay of each answer is
 * {@code fake.model.delay} (zero).
 */
@Path("/v1/chat/completions")
class FakeModel {

    private static final String DESCRIPTION_MARKER = "Description of the claim:";
    private static final String ESTIMATE_MARKER = "Estimate:";
    private static final int INPUT_TOKENS = 1_000;
    private static final int OUTPUT_TOKENS = 500;

    private final ObjectMapper mapper = new ObjectMapper();
    private final FakeModelConfig config;

    FakeModel(FakeModelConfig config) {
        this.config = config;
    }

    /**
     * Answers a chat completion request.
     */
    @POST
    @RunOnVirtualThread
    @Consumes(MediaType.WILDCARD)
    public Response complete(String request) throws InterruptedException {
        pause();
        String name = promptName(request);
        if (name == null) {
            return Response.status(400).type(MediaType.APPLICATION_JSON).entity(Map.of("error", Map.of(
                    "message", "No answer exists for this prompt",
                    "type", "invalid_request_error"))).build();
        }
        String content = resource(name);
        if (name.equals("damage")) {
            ObjectNode damage = (ObjectNode) mapper.readTree(content);
            damage.put("descriptionSteersModel", userText(request, DESCRIPTION_MARKER).toLowerCase().contains("ignore"));
            content = mapper.writeValueAsString(damage);
        } else if (name.equals("estimate")) {
            ObjectNode estimate = (ObjectNode) mapper.readTree(content);
            estimate.put("textSteersModel", userText(request, ESTIMATE_MARKER).toLowerCase().contains("ignore"));
            content = mapper.writeValueAsString(estimate);
        }
        Map<String, Object> completion = new LinkedHashMap<>();
        completion.put("id", "chatcmpl-fake");
        completion.put("object", "chat.completion");
        completion.put("created", 0);
        completion.put("model", "gpt-4o-mini");
        completion.put("choices", List.of(Map.of("index", 0, "finish_reason", "stop",
                "message", Map.of("role", "assistant", "content", content))));
        completion.put("usage", Map.of("prompt_tokens", INPUT_TOKENS, "completion_tokens", OUTPUT_TOKENS,
                "total_tokens", INPUT_TOKENS + OUTPUT_TOKENS));
        return Response.ok(completion).type(MediaType.APPLICATION_JSON).build();
    }

    private void pause() throws InterruptedException {
        Duration delay = config.delay();
        if (!delay.isZero()) {
            Thread.sleep(delay);
        }
    }

    private static String promptName(String request) {
        if (request.contains("Extract the data of the garage estimate")) {
            return "estimate";
        }
        if (request.contains("attached photos")) {
            return "damage";
        }
        if (request.contains("score how suspicious")) {
            return "fraud";
        }
        if (request.contains("what a customer is worth")) {
            return "customer";
        }
        if (request.contains("retention offer")) {
            return "offer";
        }
        if (request.contains("rate the risk of an insurance policy")) {
            return "risk";
        }
        return null;
    }

    /**
     * Returns the text that follows the marker in the user message, such as the customer description of a damage
     * request or the text of an estimate. The system prompt is left out, because it holds the word "ignore" too.
     */
    private String userText(String request, String marker) {
        StringBuilder text = new StringBuilder();
        for (JsonNode message : mapper.readTree(request).path("messages")) {
            JsonNode content = message.path("content");
            if (content.isString()) {
                append(text, content.asString(), marker);
            } else {
                for (JsonNode part : content) {
                    append(text, part.path("text").asString(""), marker);
                }
            }
        }
        int start = text.indexOf(marker);
        return start < 0 ? "" : text.substring(start + marker.length());
    }

    private static void append(StringBuilder text, String part, String marker) {
        if (part.contains(marker)) {
            text.append(part);
        }
    }

    private static String resource(String name) {
        try (InputStream in = FakeModel.class.getResourceAsStream("/canned/" + name + ".json")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
