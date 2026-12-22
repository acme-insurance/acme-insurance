package org.acme.sdlc;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TranscriptTest {

    private static String text(String text) {
        return "{\"type\":\"assistant\",\"message\":{\"content\":[{\"type\":\"text\",\"text\":" + quote(text) + "}]}}";
    }

    private static String quote(String text) {
        return Json.MAPPER.writeValueAsString(text);
    }

    private static final String TOOL_USE =
            "{\"type\":\"assistant\",\"message\":{\"content\":[{\"type\":\"tool_use\",\"name\":\"Bash\",\"input\":{\"command\":\"echo {\\\"stage\\\":1}\"}}]}}";
    private static final String TOOL_RESULT =
            "{\"type\":\"user\",\"message\":{\"content\":[{\"type\":\"tool_result\",\"content\":\"{\\\"stage\\\":\\\"triage\\\",\\\"issue\\\":1}\"}]}}";

    private static String result(String subtype, boolean error, String result) {
        return "{\"type\":\"result\",\"subtype\":\"" + subtype + "\",\"is_error\":" + error
                + ",\"total_cost_usd\":0.42,\"result\":" + quote(result) + "}";
    }

    @Test
    void findsTheStageObjectInAnEarlierMessage() {
        var json = "{\"stage\":\"triage\",\"issue\":94,\"verdict\":\"ambiguous\",\"proposal\":{\"kind\":\"questions\",\"body\":\"line 1\\nline 2\"}}";
        var out = String.join("\n",
                "{\"type\":\"system\",\"subtype\":\"init\"}",
                TOOL_USE,
                TOOL_RESULT,
                text("```json\n" + json + "\n```"),
                text("Triage of issue 94 is finished. The JSON above is the final output."),
                result("success", false, "Triage of issue 94 is finished. The JSON above is the final output."));

        var parsed = Transcript.parse(out);

        assertThat(parsed.failure()).isNull();
        assertThat(parsed.cost()).isEqualTo(0.42);
        assertThat(Json.lastObject(parsed.text())).hasValueSatisfying(node -> {
            assertThat(node.path("issue").asInt()).isEqualTo(94);
            assertThat(node.path("verdict").asString()).isEqualTo("ambiguous");
        });
    }

    @Test
    void ignoresToolCallsAndToolResults() {
        var out = String.join("\n", TOOL_USE, TOOL_RESULT, text("I could not finish."), result("success", false, "I could not finish."));

        assertThat(Json.lastObject(Transcript.parse(out).text())).isEmpty();
    }

    @Test
    void takesTheLastStageObjectAcrossMessages() {
        var out = String.join("\n",
                text("{\"stage\":\"review\",\"pr\":1}"),
                text("Corrected: {\"stage\":\"review\",\"pr\":2}"),
                result("success", false, "Corrected: {\"stage\":\"review\",\"pr\":2}"));

        assertThat(Json.lastObject(Transcript.parse(out).text()))
                .hasValueSatisfying(node -> assertThat(node.path("pr").asInt()).isEqualTo(2));
    }

    @Test
    void reportsARunThatEndedInError() {
        var out = String.join("\n", text("Reading the issue."), result("error_max_turns", true, ""));

        assertThat(Transcript.parse(out).failure()).isEqualTo("the agent run ended with error_max_turns");
    }

    @Test
    void reportsAnOutputWithoutAResultEvent() {
        var parsed = Transcript.parse("Already up to date.\n" + text("partial"));

        assertThat(parsed.failure()).isEqualTo("the agent output has no result event");
        assertThat(parsed.text()).isEqualTo("partial");
    }

    @Test
    void skipsLinesThatAreNotEvents() {
        var out = String.join("\n", "warning: something", "{not json", text("{\"stage\":\"rework\",\"pr\":7}"),
                result("success", false, "{\"stage\":\"rework\",\"pr\":7}"));

        var parsed = Transcript.parse(out);

        assertThat(parsed.failure()).isNull();
        assertThat(Json.lastObject(parsed.text())).hasValueSatisfying(node -> assertThat(node.path("pr").asInt()).isEqualTo(7));
    }

    private static final String RULES = "# Code review rules\n\n## Java\n- No empty catch blocks\n\n## Messaging\n- Failure strategy defined\n";

    private static String toolResult(String content) {
        return "{\"type\":\"user\",\"message\":{\"content\":[{\"type\":\"tool_result\",\"content\":" + content + "}]}}";
    }

    @Test
    void aFileIsReadWhenEveryLineIsInTheToolResults() {
        assertThat(Transcript.parse(toolResult(quote(RULES))).hasRead(RULES)).isTrue();
        // The Read tool numbers the lines and can return blocks; two calls can cover the file together.
        var parts = toolResult(quote("1\t# Code review rules\n2\t\n3\t## Java\n4\t- No empty catch blocks")) + "\n"
                + toolResult("[{\"type\":\"text\",\"text\":" + quote("6\t## Messaging\n7\t- Failure strategy defined") + "}]");
        assertThat(Transcript.parse(parts).hasRead(RULES)).isTrue();
    }

    @Test
    void aFileCutShortIsNotRead() {
        assertThat(Transcript.parse(toolResult(quote("# Code review rules\n\n## Java\n- No empty catch blocks"))).hasRead(RULES)).isFalse();
    }

    @Test
    void whatTheAgentWritesIsNotARead() {
        assertThat(Transcript.parse(text(RULES)).hasRead(RULES)).isFalse();
    }
}
