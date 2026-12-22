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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Checks the amount parsing of the decision form on the pure ES module, through GraalJS.
 */
class DecisionAmountTest {

    private static final String AMOUNT_ERROR =
            "The amount must be a plain decimal with at most 10 integer digits and 2 decimals";

    private static Context context;
    private static Value parseAmount;

    @BeforeAll
    static void load() throws IOException {
        context = Context.newBuilder("js").allowExperimentalOptions(true)
                .option("js.esm-eval-returns-exports", "true").build();
        try (InputStream in = DecisionAmountTest.class.getResourceAsStream("/web/app/amount.js")) {
            String code = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            Source source = Source.newBuilder("js", code, "amount.mjs").build();
            parseAmount = context.eval(source).getMember("parseAmount");
        }
    }

    @AfterAll
    static void close() {
        context.close();
    }

    private static Value parse(String text) {
        return parseAmount.execute(text);
    }

    @Test
    void aPlainDecimalBecomesTheTextOfAJsonNumber() {
        Value result = parse("1250.50");

        assertThat(result.hasMember("error")).isFalse();
        assertThat(result.getMember("json").asString()).isEqualTo("1250.50");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "0.5", "9999999999", "9999999999.99", "10"})
    void plainDecimalsAreAccepted(String text) {
        assertThat(parse(text).getMember("json").asString()).isEqualTo(text);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1e3", "0x10", "1250.505", "12345678901", "12345678901.50", "1,5", "-5", "+5",
            ".5", "5.", "01", "Infinity", "NaN", "1 000"})
    void anythingElseIsRefusedWithTheAmountError(String text) {
        Value result = parse(text);

        assertThat(result.hasMember("json")).isFalse();
        assertThat(result.getMember("error").asString()).isEqualTo(AMOUNT_ERROR);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "0.00"})
    void emptyOrZeroAsksForAnAmountMoreThanZero(String text) {
        Value result = parse(text);

        assertThat(result.hasMember("json")).isFalse();
        assertThat(result.getMember("error").asString())
                .isEqualTo("Enter the approved amount in euros, more than 0");
    }
}
