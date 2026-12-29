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
 * Checks what the inbox and the decision form show for a claim without an amount, on the pure ES module, through
 * GraalJS.
 */
class AdjusterHelpersTest {

    private static Context context;
    private static Value exports;

    @BeforeAll
    static void load() throws IOException {
        context = Context.newBuilder("js").allowExperimentalOptions(true)
                .option("js.esm-eval-returns-exports", "true").build();
        try (InputStream in = AdjusterHelpersTest.class.getResourceAsStream("/web/app/adjuster.js")) {
            String code = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            exports = context.eval(Source.newBuilder("js", code, "adjuster.mjs").build());
        }
    }

    @AfterAll
    static void close() {
        context.close();
    }

    @Test
    void ac5TheInboxShowsNoAmountForAClaimWithoutPayableAmount() {
        assertThat(exports.getMember("payableLabel").execute((Object) null).asString()).isEqualTo("No amount");
        assertThat(exports.getMember("payableLabel").execute(context.eval("js", "undefined")).asString())
                .isEqualTo("No amount");
    }

    @Test
    void ac5TheInboxShowsTheAmountInEurosWhenThereIsOne() {
        assertThat(exports.getMember("payableLabel").execute(950.5).asString()).contains("950.50").contains("€");
    }

    @Test
    void ac5TheDecisionFormAcceptsAFailedClaimAndAnAwaitingClaimOnly() {
        Value waits = exports.getMember("waitsForAdjuster");

        assertThat(waits.execute("ASSESSMENT_FAILED").asBoolean()).isTrue();
        assertThat(waits.execute("AWAITING_ADJUSTER").asBoolean()).isTrue();
        assertThat(waits.execute("APPROVED").asBoolean()).isFalse();
        assertThat(waits.execute("REGISTERED").asBoolean()).isFalse();
    }

    @Test
    void ac5TheDecisionFormSuggestsNoAmountForAClaimWithoutProposal() {
        Value suggested = exports.getMember("suggestedAmount");

        assertThat(suggested.execute(context.eval("js", "({status: 'ASSESSMENT_FAILED', proposal: null})")).asString())
                .isEmpty();
        assertThat(suggested.execute(
                context.eval("js", "({proposal: {coverage: {payableAmount: 4800}}})")).asString())
                .isEqualTo("4800.00");
    }

    @Test
    void ac1TheClaimViewLinksAFailedClaimToTheDecisionForm() {
        assertThat(exports.getMember("decideHref").execute("ASSESSMENT_FAILED", "c 1").asString())
                .isEqualTo("#/adjuster/c%201");
    }

    @Test
    void ac2TheClaimViewStillLinksAnAwaitingClaimToTheDecisionForm() {
        assertThat(exports.getMember("decideHref").execute("AWAITING_ADJUSTER", "abc").asString())
                .isEqualTo("#/adjuster/abc");
    }

    @Test
    void ac3TheClaimViewShowsNoDecideLinkInAnyOtherStatus() {
        Value href = exports.getMember("decideHref");

        for (String status : new String[] {"REGISTERED", "APPROVED", "REJECTED", "PAID", "PAYMENT_REJECTED"}) {
            assertThat(href.execute(status, "abc").isNull()).as(status).isTrue();
        }
    }
}
