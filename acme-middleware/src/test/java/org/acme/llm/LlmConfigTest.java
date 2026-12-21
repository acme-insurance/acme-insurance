package org.acme.llm;

import java.time.Duration;

import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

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
    void ac3TheDefaultsKeepThe30SecondModelTimeoutAndTheCallTimeoutOf60Seconds() {
        LlmConfig config = map("acme.llm.model-name", "m");

        assertThat(config.timeout()).isEqualTo(Duration.ofSeconds(30));
        assertThat(config.callTimeout()).isEqualTo(60);
        assertThatCode(() -> LlmTimeoutCheck.check(config)).doesNotThrowAnyException();
    }
}
