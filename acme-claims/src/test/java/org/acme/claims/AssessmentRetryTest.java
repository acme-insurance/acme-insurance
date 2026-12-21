package org.acme.claims;

import dev.langchain4j.exception.InternalServerException;
import dev.langchain4j.exception.RateLimitException;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which failures are transient, and the wait between attempts.
 */
class AssessmentRetryTest {

    @Test
    void rateLimitAndServerErrorAreTransientAnywhereInTheCauseChain() {
        assertThat(AssessmentRetry.isTransient(new RateLimitException("slow down"))).isTrue();
        assertThat(AssessmentRetry.isTransient(new RuntimeException("step", new RuntimeException("agent",
                new InternalServerException("503"))))).isTrue();
    }

    @Test
    void connectionFailureIsTransient() {
        assertThat(AssessmentRetry.isTransient(new RuntimeException("step", new ConnectException("refused"))))
                .isTrue();
        assertThat(AssessmentRetry.isTransient(new RuntimeException("step", new IOException("reset")))).isTrue();
    }

    @Test
    void timeoutIsNotTransient() {
        assertThat(AssessmentRetry.isTransient(new RuntimeException(new dev.langchain4j.exception.TimeoutException("t"))))
                .isFalse();
        assertThat(AssessmentRetry.isTransient(new RuntimeException(
                new org.eclipse.microprofile.faulttolerance.exceptions.TimeoutException("t")))).isFalse();
        assertThat(AssessmentRetry.isTransient(new RuntimeException(new HttpTimeoutException("t")))).isFalse();
        assertThat(AssessmentRetry.isTransient(new RuntimeException(new SocketTimeoutException("t")))).isFalse();
    }

    @Test
    void otherFailuresAreNotTransient() {
        assertThat(AssessmentRetry.isTransient(new IllegalArgumentException("cannot be mapped"))).isFalse();
        assertThat(AssessmentRetry.isTransient(new RuntimeException("step"))).isFalse();
    }

    @Test
    void delayDoublesAfterEachAttempt() {
        Duration base = Duration.ofSeconds(30);

        assertThat(AssessmentRetry.delayAfter(base, 1)).isEqualTo(Duration.ofSeconds(30));
        assertThat(AssessmentRetry.delayAfter(base, 2)).isEqualTo(Duration.ofSeconds(60));
        assertThat(AssessmentRetry.delayAfter(base, 3)).isEqualTo(Duration.ofSeconds(120));
    }
}
