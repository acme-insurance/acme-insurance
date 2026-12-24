package org.acme.llm;

import java.time.Duration;

import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LlmConfigTest {

    private static LlmConfig map(String... pairs) {
        SmallRyeConfigBuilder builder = new SmallRyeConfigBuilder().addDefaultInterceptors().addDiscoveredConverters().withMapping(LlmConfig.class);
        for (int i = 0; i < pairs.length; i += 2) {
            builder.withDefaultValue(pairs[i], pairs[i + 1]);
        }
        SmallRyeConfig config = builder.build();
        return config.getConfigMapping(LlmConfig.class);
    }

    @Test
    void ac1TheAcmeLlmSettingsAreReadFromTheMiddlewareMapping() {
        LlmConfig config = map("acme.llm.timeout", "10s", "acme.llm.call-timeout", "25", "acme.llm.model-name", "m");

        assertThat(config.timeout()).isEqualTo(Duration.ofSeconds(10));
        assertThat(config.callTimeout()).isEqualTo(25);
        assertThat(config.modelName()).isEqualTo("m");
    }

    @Test
    void ac1ThePricesAreReadPerModel() {
        LlmConfig config = map("acme.llm.model-name", "m",
                "acme.llm.prices.\"gpt-4o-mini\".input-per-million", "1",
                "acme.llm.prices.\"gpt-4o-mini\".output-per-million", "2.5");

        assertThat(config.prices()).containsOnlyKeys("gpt-4o-mini");
        assertThat(config.prices().get("gpt-4o-mini").inputPerMillion()).isEqualByComparingTo("1");
        assertThat(config.prices().get("gpt-4o-mini").outputPerMillion()).isEqualByComparingTo("2.5");
    }

    @Test
    void ac3WithoutPricesTheMapIsEmpty() {
        assertThat(map("acme.llm.model-name", "m").prices()).isEmpty();
    }

    @Test
    void ac4ANegativePriceFailsWithTheKey() {
        LlmConfig config = map("acme.llm.model-name", "m",
                "acme.llm.prices.\"gpt-4o-mini\".input-per-million", "1",
                "acme.llm.prices.\"gpt-4o-mini\".output-per-million", "-2");

        assertThatThrownBy(() -> LlmPriceCheck.check(config)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("acme.llm.prices.\"gpt-4o-mini\".output-per-million");
    }

    @Test
    void ac4APriceOfZeroIsAccepted() {
        LlmConfig config = map("acme.llm.model-name", "m",
                "acme.llm.prices.\"free\".input-per-million", "0",
                "acme.llm.prices.\"free\".output-per-million", "0");

        assertThatCode(() -> LlmPriceCheck.check(config)).doesNotThrowAnyException();
    }

    @Test
    void ac3TheDefaultsKeepThe30SecondModelTimeoutAndTheCallTimeoutOf60Seconds() {
        LlmConfig config = map("acme.llm.model-name", "m");

        assertThat(config.timeout()).isEqualTo(Duration.ofSeconds(30));
        assertThat(config.callTimeout()).isEqualTo(60);
        assertThatCode(() -> LlmTimeoutCheck.check(config)).doesNotThrowAnyException();
    }
}
