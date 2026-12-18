package org.acme.claims.damage;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The term list is read from configuration. A plain config test: no application start is needed.
 */
class HealthRedactionConfiguredTermsTest {

    @Test
    void ac5TheTermListIsReadFromConfiguration() {
        HealthRedactionConfig config = new SmallRyeConfigBuilder()
                .withSources(new PropertiesConfigSource(
                        Map.of("acme.claims.health-redaction.terms", "lumbago,shingles"), "test", 100))
                .withMapping(HealthRedactionConfig.class)
                .build()
                .getConfigMapping(HealthRedactionConfig.class);

        assertThat(config.terms()).containsExactly("lumbago", "shingles");
    }
}
