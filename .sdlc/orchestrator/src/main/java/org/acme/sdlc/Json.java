package org.acme.sdlc;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Optional;

final class Json {

    static final ObjectMapper MAPPER = new ObjectMapper();

    private Json() {
    }

    /** The JSON object a stage ends with: only whitespace or a closing code fence may follow it. */
    static Optional<JsonNode> lastObject(String text) {
        var trimmed = text.strip();
        if (trimmed.endsWith("```")) {
            trimmed = trimmed.substring(0, trimmed.length() - 3).strip();
        }
        if (!trimmed.endsWith("}")) {
            return Optional.empty();
        }
        // The outermost object starts at the first '{' from which the rest of the text parses.
        for (int i = trimmed.indexOf('{'); i >= 0; i = trimmed.indexOf('{', i + 1)) {
            try {
                var node = MAPPER.readTree(trimmed.substring(i));
                if (node != null && node.isObject()) {
                    return Optional.of(node);
                }
            } catch (Exception notJsonFromHere) {
                // try the next '{'
            }
        }
        return Optional.empty();
    }
}
