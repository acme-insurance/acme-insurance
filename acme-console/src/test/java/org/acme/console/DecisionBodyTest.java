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
 * Checks the request body of the decision form on the pure ES module, through GraalJS.
 */
class DecisionBodyTest {

    private static Context context;
    private static Value buildDecisionBody;

    @BeforeAll
    static void load() throws IOException {
        context = Context.newBuilder("js").allowExperimentalOptions(true)
                .option("js.esm-eval-returns-exports", "true").build();
        try (InputStream in = DecisionBodyTest.class.getResourceAsStream("/web/app/amount.js")) {
            String code = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            Source source = Source.newBuilder("js", code, "amount.mjs").build();
            buildDecisionBody = context.eval(source).getMember("buildDecisionBody");
        }
    }

    @AfterAll
    static void close() {
        context.close();
    }

    private static Value object(String literal) {
        return context.eval("js", "(" + literal + ")");
    }

    private static Value parse(String json) {
        return context.eval("js", "JSON.parse").execute(json);
    }

    @Test
    void theBodyHoldsTheRequestFieldsAndTheAmountAsANumber() {
        Value request = object("{outcome: 'APPROVED', adjuster: 'Sam', rationale: 'Covered'}");

        String body = buildDecisionBody.execute(request, "1250.50").asString();

        Value parsed = parse(body);
        assertThat(parsed.getMember("outcome").asString()).isEqualTo("APPROVED");
        assertThat(parsed.getMember("adjuster").asString()).isEqualTo("Sam");
        assertThat(parsed.getMember("rationale").asString()).isEqualTo("Covered");
        assertThat(parsed.getMember("amount").isNumber()).isTrue();
        assertThat(parsed.getMember("amount").asDouble()).isEqualTo(1250.5);
        assertThat(body).endsWith("\"amount\":1250.50}");
    }

    @Test
    void withoutAnAmountTheBodyIsTheRequestAsJson() {
        Value request = object("{outcome: 'REJECTED', adjuster: 'Sam', rationale: 'Not covered'}");

        String body = buildDecisionBody.execute(request, (Object) null).asString();

        assertThat(body).isEqualTo("{\"outcome\":\"REJECTED\",\"adjuster\":\"Sam\",\"rationale\":\"Not covered\"}");
    }

    @Test
    void anEmptyRequestWithAnAmountGivesABodyWithOnlyTheAmount() {
        String body = buildDecisionBody.execute(object("{}"), "10").asString();

        Value parsed = parse(body);
        assertThat(parsed.getMemberKeys()).containsExactly("amount");
        assertThat(parsed.getMember("amount").asInt()).isEqualTo(10);
    }
}
