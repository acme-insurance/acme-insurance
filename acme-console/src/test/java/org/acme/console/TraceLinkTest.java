package org.acme.console;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Checks the link to the trace of an agent call, on the pure ES module, through GraalJS.
 */
class TraceLinkTest {

    private static final String URL = "http://localhost:3000/explore?traceId={traceId}";

    private static Context context;
    private static Value traceLink;

    @BeforeAll
    static void load() throws IOException {
        context = Context.newBuilder("js").allowExperimentalOptions(true)
                .option("js.esm-eval-returns-exports", "true").build();
        try (InputStream in = TraceLinkTest.class.getResourceAsStream("/web/app/audit.js")) {
            String code = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            traceLink = context.eval(Source.newBuilder("js", code, "audit.mjs").build()).getMember("traceLink");
        }
    }

    @AfterAll
    static void close() {
        context.close();
    }

    private static Value entry(String action, String details) {
        return context.eval("js", "({action: '" + action + "', details: " + details + "})");
    }

    @Test
    void anAgentCallWithATraceIdLinksToItsTrace() {
        Value entry = entry("agent-call", "JSON.stringify({traceId: 'abc123'})");

        assertThat(traceLink.execute(entry, URL).asString())
                .isEqualTo("http://localhost:3000/explore?traceId=abc123");
    }

    @Test
    void noLinkWithoutAUrlATraceIdOrAnAgentCall() {
        assertThat(traceLink.execute(entry("agent-call", "JSON.stringify({traceId: 'abc123'})"), null).asString())
                .isEmpty();
        assertThat(traceLink.execute(entry("agent-call", "JSON.stringify({traceId: null})"), URL).asString())
                .isEmpty();
        assertThat(traceLink.execute(entry("agent-call", "'not json'"), URL).asString()).isEmpty();
        assertThat(traceLink.execute(entry("FRAUD_SCORED", "JSON.stringify({traceId: 'abc123'})"), URL).asString())
                .isEmpty();
    }
}
