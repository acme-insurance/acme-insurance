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
 * Checks the warning the audit note shows for a changed entry, on the pure ES module, through GraalJS.
 */
class AuditWarningTest {

    private static Context context;
    private static Value exports;

    @BeforeAll
    static void load() throws IOException {
        context = Context.newBuilder("js").allowExperimentalOptions(true)
                .option("js.esm-eval-returns-exports", "true").build();
        try (InputStream in = AuditWarningTest.class.getResourceAsStream("/web/app/audit.js")) {
            String code = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            exports = context.eval(Source.newBuilder("js", code, "audit.mjs").build());
        }
    }

    @AfterAll
    static void close() {
        context.close();
    }

    @Test
    void ac1AChangedEntryHasAWarningInText() {
        Value entry = context.eval("js", "({actor: 'FraudScorer', action: 'FRAUD_SCORED', changed: true})");

        assertThat(exports.getMember("changedWarning").execute(entry).asString()).containsIgnoringCase("changed");
    }

    @Test
    void ac2AnUnchangedEntryHasNoWarning() {
        Value warning = exports.getMember("changedWarning");

        assertThat(warning.execute(context.eval("js", "({changed: false})")).asString()).isEmpty();
        assertThat(warning.execute(context.eval("js", "({})")).asString()).isEmpty();
    }
}
