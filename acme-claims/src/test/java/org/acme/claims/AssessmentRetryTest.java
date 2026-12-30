package org.acme.claims;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The wait between attempts.
 */
class AssessmentRetryTest {

    @Test
    void delayDoublesAfterEachAttempt() {
        Duration base = Duration.ofSeconds(30);

        assertThat(AssessmentRetry.delayAfter(base, 1)).isEqualTo(Duration.ofSeconds(30));
        assertThat(AssessmentRetry.delayAfter(base, 2)).isEqualTo(Duration.ofSeconds(60));
        assertThat(AssessmentRetry.delayAfter(base, 3)).isEqualTo(Duration.ofSeconds(120));
    }
}
