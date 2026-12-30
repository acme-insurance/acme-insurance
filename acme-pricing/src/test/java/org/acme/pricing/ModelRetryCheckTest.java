package org.acme.pricing;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class ModelRetryCheckTest {

    private static final Duration DELAY = Duration.ofSeconds(10);
    private static final Duration CALL_TIMEOUT = Duration.ofSeconds(60);

    @Test
    void ac4AnAgeLimitEqualToTheTotalTimeOfTheAttemptsFailsAndNamesTheSettings() {
        assertThatThrownBy(() -> ModelRetryCheck.check(3, DELAY, CALL_TIMEOUT, Duration.ofSeconds(200)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mp.messaging.incoming.claim-approved.throttled.unprocessed-record-max-age.ms")
                .hasMessageContaining("acme.pricing.model-retry.max-attempts")
                .hasMessageContaining("acme.pricing.model-retry.delay")
                .hasMessageContaining("acme.llm.call-timeout");
    }

    @Test
    void ac4TheOldAgeLimitOf180SecondsFailsWithTheDefaults() {
        assertThatThrownBy(() -> ModelRetryCheck.check(3, DELAY, CALL_TIMEOUT, Duration.ofSeconds(180)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void ac4AnAgeLimitAboveTheTotalTimeOfTheAttemptsPasses() {
        assertThatCode(() -> ModelRetryCheck.check(3, DELAY, CALL_TIMEOUT, Duration.ofSeconds(240)))
                .doesNotThrowAnyException();
    }

    @Test
    void ac4OneAttemptHasNoPause() {
        assertThatCode(() -> ModelRetryCheck.check(1, DELAY, CALL_TIMEOUT, Duration.ofSeconds(61)))
                .doesNotThrowAnyException();
    }
}
