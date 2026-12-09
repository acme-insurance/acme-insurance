package org.acme.claims.llm;

import java.io.IOException;
import java.net.URL;
import java.util.Map;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks how the OpenAI key resolves per profile, from the real application.properties.
 */
class OpenAiKeyProfileTest {

    private static final String KEY = "quarkus.langchain4j.openai.api-key";

    private static SmallRyeConfig config(String profile, Map<String, String> env) throws IOException {
        URL url = Thread.currentThread().getContextClassLoader().getResource("application.properties");
        return new SmallRyeConfigBuilder()
                .withProfile(profile)
                .withSources(new PropertiesConfigSource(url))
                .withSources(new PropertiesConfigSource(env, "env", 400))
                .build();
    }

    @Test
    void prodWithoutKeyFailsNamingTheVariable() {
        assertThatThrownBy(() -> config("prod", Map.of()).getValue(KEY, String.class))
                .hasMessageContaining("OPENAI_API_KEY");
    }

    @Test
    void prodWithKeyStarts() throws IOException {
        assertThat(config("prod", Map.of("OPENAI_API_KEY", "secret-value")).getValue(KEY, String.class))
                .isEqualTo("secret-value");
    }

    @Test
    void devAndTestWithoutKeyStart() throws IOException {
        assertThat(config("dev", Map.of()).getValue(KEY, String.class)).isNotBlank();
        assertThat(config("test", Map.of()).getValue(KEY, String.class)).isNotBlank();
    }
}
