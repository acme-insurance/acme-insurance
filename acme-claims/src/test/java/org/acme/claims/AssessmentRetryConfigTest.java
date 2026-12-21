package org.acme.claims;

import io.quarkus.runtime.configuration.DurationConverter;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import io.smallrye.config.validator.BeanValidationConfigValidatorImpl;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks the defaults and the validation of {@link AssessmentRetryConfig}.
 */
class AssessmentRetryConfigTest {

    private static SmallRyeConfigBuilder builder(Map<String, String> values) {
        return new SmallRyeConfigBuilder().withConverter(Duration.class, 100, new DurationConverter())
                .withValidator(new BeanValidationConfigValidatorImpl())
                .withSources(new PropertiesConfigSource(values, "test", 100))
                .withMapping(AssessmentRetryConfig.class);
    }

    @Test
    void defaultsAreThreeAttemptsAndThirtySeconds() {
        AssessmentRetryConfig config = builder(Map.of()).build().getConfigMapping(AssessmentRetryConfig.class);

        assertThat(config.maxAssessmentAttempts()).isEqualTo(3);
        assertThat(config.assessmentRetryDelay()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void fewerThanOneAttemptFailsValidationAndNamesTheProperty() {
        assertThatThrownBy(() -> builder(Map.of("acme.claims.max-assessment-attempts", "0")).build())
                .hasMessageContaining("acme.claims.max-assessment-attempts");
    }
}
