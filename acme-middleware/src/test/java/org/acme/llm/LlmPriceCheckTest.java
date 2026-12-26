package org.acme.llm;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;

import io.quarkus.runtime.StartupEvent;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LlmPriceCheckTest {

    private static LlmPriceCheck checkWith(BigDecimal input, BigDecimal output) {
        LlmConfig.ModelPrice price = new LlmConfig.ModelPrice() {
            @Override
            public BigDecimal inputPerMillion() {
                return input;
            }

            @Override
            public BigDecimal outputPerMillion() {
                return output;
            }
        };
        return new LlmPriceCheck(
                new TestLlmConfig(Duration.ofSeconds(30), 60, "m", Map.of("gpt-4o-mini", price)));
    }

    @Test
    void ac1StartupFailsWhenAPriceIsNegativeAndNamesTheConfigurationKey() {
        LlmPriceCheck check = checkWith(BigDecimal.ONE, new BigDecimal("-2"));

        assertThatThrownBy(() -> check.onStart(new StartupEvent())).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("acme.llm.prices.\"gpt-4o-mini\".output-per-million");
    }

    @Test
    void ac1StartupFailsWhenTheInputPriceIsNegativeAndNamesTheConfigurationKey() {
        LlmPriceCheck check = checkWith(new BigDecimal("-1"), BigDecimal.ZERO);

        assertThatThrownBy(() -> check.onStart(new StartupEvent())).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("acme.llm.prices.\"gpt-4o-mini\".input-per-million");
    }

    @Test
    void ac2StartupPassesWhenAllPricesAreZeroOrMore() {
        LlmPriceCheck check = checkWith(BigDecimal.ZERO, BigDecimal.ZERO);

        assertThatCode(() -> check.onStart(new StartupEvent())).doesNotThrowAnyException();
    }
}
