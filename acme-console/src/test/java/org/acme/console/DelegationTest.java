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
 * Checks who each audit entry was done for and the adjuster field of the decision form, on the pure ES modules,
 * through GraalJS.
 */
class DelegationTest {

    private static Context context;
    private static Value audit;
    private static Value adjuster;

    @BeforeAll
    static void load() throws IOException {
        context = Context.newBuilder("js").allowExperimentalOptions(true)
                .option("js.esm-eval-returns-exports", "true").build();
        audit = module("audit");
        adjuster = module("adjuster");
    }

    private static Value module(String name) throws IOException {
        try (InputStream in = DelegationTest.class.getResourceAsStream("/web/app/" + name + ".js")) {
            String code = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return context.eval(Source.newBuilder("js", code, name + ".mjs").build());
        }
    }

    @AfterAll
    static void close() {
        context.close();
    }

    private String delegation(String entry) {
        return audit.getMember("delegation").execute(context.eval("js", "(" + entry + ")")).asString();
    }

    @Test
    void ac4AnAgentCallShowsThePersonAndTheWorkload() {
        assertThat(delegation("{action: 'agent-call', onBehalfOf: 'marie', workload: 'acme-claims'}"))
                .isEqualTo("for marie, by acme-claims");
    }

    @Test
    void ac4ADecisionShowsThePersonAndTheWorkload() {
        assertThat(delegation("{action: 'decision', onBehalfOf: 'dupont', workload: 'acme-claims'}"))
                .isEqualTo("for dupont, by acme-claims");
    }

    @Test
    void ac4AnEntryWithoutPersonShowsTheWorkloadOnly() {
        assertThat(delegation("{action: 'agent-call', onBehalfOf: null, workload: 'acme-claims'}"))
                .isEqualTo("by acme-claims");
    }

    @Test
    void ac4AnEntryWithoutWorkloadShowsNothing() {
        assertThat(delegation("{action: 'agent-call', onBehalfOf: 'marie', workload: null}")).isEmpty();
    }

    @Test
    void ac4RoutingAndCoverageEntriesShowNothing() {
        assertThat(delegation("{action: 'routing', onBehalfOf: 'marie', workload: 'acme-claims'}")).isEmpty();
        assertThat(delegation("{action: 'coverage', onBehalfOf: 'marie', workload: 'acme-claims'}")).isEmpty();
    }

    @Test
    void ac5ASignedInNameFillsTheAdjusterFieldAndLocksIt() {
        Value field = adjuster.getMember("adjusterField").execute(context.eval("js", "({name: 'dupont', roles: []})"));

        assertThat(field.getMember("value").asString()).isEqualTo("dupont");
        assertThat(field.getMember("readOnly").asBoolean()).isTrue();
    }

    @Test
    void ac5WithoutNameTheAdjusterFieldIsEmptyAndEditable() {
        for (String me : new String[] { "undefined", "null", "({name: null, roles: []})", "({name: '', roles: []})" }) {
            Value field = adjuster.getMember("adjusterField").execute(context.eval("js", me));

            assertThat(field.getMember("value").asString()).as(me).isEmpty();
            assertThat(field.getMember("readOnly").asBoolean()).as(me).isFalse();
        }
    }
}
