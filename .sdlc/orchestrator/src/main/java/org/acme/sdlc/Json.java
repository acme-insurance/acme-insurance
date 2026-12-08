package org.acme.sdlc;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ObjectReader;

import java.util.Optional;

final class Json {

    static final ObjectMapper MAPPER = new ObjectMapper();

    private static final ObjectReader ONE_VALUE = MAPPER.readerFor(JsonNode.class)
            .without(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private Json() {
    }

    /**
     * The stage's result: the last JSON object in the text that has a "stage" field. Agents are asked to end with it,
     * but sometimes add a remark after it.
     */
    static Optional<JsonNode> lastObject(String text) {
        JsonNode last = null;
        for (int i = text.indexOf('{'); i >= 0; i = text.indexOf('{', i + 1)) {
            // Read one value from here and ignore what follows it.
            try {
                JsonNode node = ONE_VALUE.readValue(text.substring(i));
                if (node != null && node.isObject() && node.has("stage")) {
                    last = node;
                }
            } catch (Exception notJsonFromHere) {
                // try the next '{'
            }
        }
        return Optional.ofNullable(last);
    }
}
