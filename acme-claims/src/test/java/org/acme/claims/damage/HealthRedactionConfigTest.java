package org.acme.claims.damage;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The default term list of {@link HealthRedactionConfig}.
 */
@QuarkusTest
class HealthRedactionConfigTest {

    @Inject
    HealthRedactionConfig config;

    @Test
    void ac5DefaultListHoldsCommonInjuryAndMedicalWords() {
        assertThat(config.terms()).contains("injury", "neck", "whiplash", "hospital", "surgery", "medication");
    }
}
