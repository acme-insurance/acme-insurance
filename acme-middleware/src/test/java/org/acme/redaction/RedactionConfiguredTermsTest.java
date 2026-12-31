package org.acme.redaction;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The term list is read from configuration. A plain config test: no application start is needed.
 */
class RedactionConfiguredTermsTest {

    @Test
    void ac5TheTermListIsReadFromConfiguration() {
        RedactionConfig config = new SmallRyeConfigBuilder()
                .withSources(new PropertiesConfigSource(
                        Map.of("acme.redaction.terms", "lumbago,shingles"), "test", 100))
                .withMapping(RedactionConfig.class)
                .build()
                .getConfigMapping(RedactionConfig.class);

        assertThat(config.terms()).containsExactly("lumbago", "shingles");
    }
}
