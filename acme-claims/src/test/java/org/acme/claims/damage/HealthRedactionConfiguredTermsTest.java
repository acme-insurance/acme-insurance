package org.acme.claims.damage;

import java.util.Map;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The term list is read from configuration.
 */
@QuarkusTest
@TestProfile(HealthRedactionConfiguredTermsTest.Custom.class)
class HealthRedactionConfiguredTermsTest {

    /**
     * Replaces the default term list.
     */
    public static class Custom implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("acme.claims.health-redaction.terms", "lumbago,shingles");
        }
    }

    @Inject
    HealthRedactionConfig config;

    @Test
    void ac5TheTermListIsReadFromConfiguration() {
        assertThat(config.terms()).containsExactly("lumbago", "shingles");
    }
}
