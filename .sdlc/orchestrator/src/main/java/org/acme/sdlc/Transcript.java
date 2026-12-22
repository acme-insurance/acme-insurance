package org.acme.sdlc;

import tools.jackson.databind.JsonNode;

import java.util.ArrayList;

/**
 * Reads the output of {@code claude -p --output-format stream-json --verbose}: one JSON event per line.
 * The stage's JSON object can be in any assistant message, not only the last one: agents sometimes write it, then add
 * a summary in a final message. So the text kept here is every assistant text block, in order.
 */
final class Transcript {

    /**
     * text is every assistant text block; toolOutput is what the agent's tools returned; cost is in US dollars;
     * failure is null when the run ended normally.
     */
    record Parsed(String text, String toolOutput, double cost, String failure) {

        /** Whether the agent's tools returned every line of this file, in any number of calls. */
        boolean hasRead(String file) {
            return file.lines().map(String::strip).allMatch(toolOutput::contains);
        }
    }

    private Transcript() {
    }

    static Parsed parse(String out) {
        var texts = new ArrayList<String>();
        var toolOutput = new StringBuilder();
        double cost = 0;
        String result = null;
        String failure = "the agent output has no result event";
        for (var line : out.split("\\R")) {
            var trimmed = line.strip();
            if (!trimmed.startsWith("{")) {
                continue;
            }
            JsonNode event;
            try {
                event = Json.MAPPER.readTree(trimmed);
            } catch (RuntimeException notAnEvent) {
                continue;
            }
            switch (event.path("type").asString("")) {
                case "assistant" -> event.path("message").path("content").forEach(block -> {
                    if (block.path("type").asString("").equals("text")) {
                        texts.add(block.path("text").asString(""));
                    }
                });
                case "user" -> event.path("message").path("content").forEach(block -> {
                    if (block.path("type").asString("").equals("tool_result")) {
                        // A tool result is a string or a list of blocks.
                        var content = block.path("content");
                        toolOutput.append(content.asString("")).append('\n');
                        content.forEach(b -> toolOutput.append(b.path("text").asString("")).append('\n'));
                    }
                });
                case "result" -> {
                    cost = event.path("total_cost_usd").asDouble(0);
                    result = event.path("result").asString("");
                    var subtype = event.path("subtype").asString("");
                    failure = event.path("is_error").asBoolean(false) || !subtype.equals("success")
                            ? "the agent run ended with " + (subtype.isBlank() ? "an error" : subtype)
                            : null;
                }
                default -> {
                }
            }
        }
        if (texts.isEmpty() && result != null) {
            texts.add(result);
        }
        return new Parsed(String.join("\n\n", texts), toolOutput.toString(), cost, failure);
    }
}
