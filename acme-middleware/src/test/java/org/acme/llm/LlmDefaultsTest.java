package org.acme.llm;

import java.time.Duration;
import java.util.Map;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The LLM defaults of acme-middleware apply to an application without its own value, and lose against the
 * {@code application.properties} of an application (ordinal 250).
 */
class LlmDefaultsTest {

    private static SmallRyeConfig config(Map<String, String> application) {
        return new SmallRyeConfigBuilder().addDefaultInterceptors().addDiscoveredConverters()
                .addDefaultSources()
                .withSources(new PropertiesConfigSource(application, "application", 250))
                .withMapping(LlmConfig.class).build();
    }

    @Test
    void ac1WithoutValuesOfItsOwnTheApplicationGetsThe30sAnd60sDefaults() {
        SmallRyeConfig config = config(Map.of("acme.llm.model-name", "m"));

        LlmConfig llm = config.getConfigMapping(LlmConfig.class);
        assertThat(llm.timeout()).isEqualTo(Duration.ofSeconds(30));
        assertThat(llm.callTimeout()).isEqualTo(60);
        assertThat(config.getValue("quarkus.langchain4j.openai.timeout", Duration.class))
                .isEqualTo(Duration.ofSeconds(30));
        assertThat(config.getValue("quarkus.fault-tolerance.global.timeout.value", Integer.class)).isEqualTo(60);
    }

    @Test
    void ac2TheValuesOfTheApplicationWin() {
        SmallRyeConfig config = config(Map.of("acme.llm.model-name", "m", "acme.llm.timeout", "10s",
                "acme.llm.call-timeout", "25"));

        LlmConfig llm = config.getConfigMapping(LlmConfig.class);
        assertThat(llm.timeout()).isEqualTo(Duration.ofSeconds(10));
        assertThat(llm.callTimeout()).isEqualTo(25);
        assertThat(config.getValue("quarkus.langchain4j.openai.timeout", Duration.class))
                .isEqualTo(Duration.ofSeconds(10));
        assertThat(config.getValue("quarkus.fault-tolerance.global.timeout.value", Integer.class)).isEqualTo(25);
    }

    @Test
    void ac3TheJsonSchemaIsStrictAndTheModelNameStaysWithTheApplication() {
        SmallRyeConfig config = config(Map.of("acme.llm.model-name", "m"));

        assertThat(config.getValue("quarkus.langchain4j.openai.chat-model.response-format", String.class))
                .isEqualTo("json_schema");
        assertThat(config.getValue("quarkus.langchain4j.openai.chat-model.strict-json-schema", Boolean.class)).isTrue();
        assertThat(config.getValue("quarkus.langchain4j.openai.chat-model.model-name", String.class)).isEqualTo("m");
    }

    @Test
    void theModelDoesNotReasonByDefault() {
        SmallRyeConfig config = config(Map.of("acme.llm.model-name", "m"));

        assertThat(config.getValue("quarkus.langchain4j.openai.chat-model.reasoning-effort", String.class))
                .isEqualTo("none");
    }

    @Test
    void ac4TheOpenAiClientRetriesOnce() {
        SmallRyeConfig config = config(Map.of("acme.llm.model-name", "m"));

        assertThat(config.getValue("quarkus.langchain4j.openai.max-retries", Integer.class)).isEqualTo(1);
    }
}
