package org.acme.agentcall;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;

import dev.langchain4j.exception.InternalServerException;
import dev.langchain4j.exception.RateLimitException;
import dev.langchain4j.guardrail.OutputGuardrailException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which model errors are transient.
 */
class ModelErrorsTest {

    @Test
    void rateLimitAndServerErrorAreTransientAnywhereInTheCauseChain() {
        assertThat(ModelErrors.isTransient(new RateLimitException("slow down"))).isTrue();
        assertThat(ModelErrors.isTransient(new RuntimeException("step", new RuntimeException("agent",
                new InternalServerException("503"))))).isTrue();
    }

    @Test
    void connectionFailureIsTransient() {
        assertThat(ModelErrors.isTransient(new RuntimeException("step", new ConnectException("refused")))).isTrue();
        assertThat(ModelErrors.isTransient(new RuntimeException("step", new IOException("reset")))).isTrue();
    }

    @Test
    void timeoutIsNotTransient() {
        assertThat(ModelErrors.isTransient(new RuntimeException(new dev.langchain4j.exception.TimeoutException("t"))))
                .isFalse();
        assertThat(ModelErrors.isTransient(new RuntimeException(
                new org.eclipse.microprofile.faulttolerance.exceptions.TimeoutException("t")))).isFalse();
        assertThat(ModelErrors.isTransient(new RuntimeException(new HttpTimeoutException("t")))).isFalse();
        assertThat(ModelErrors.isTransient(new RuntimeException(new SocketTimeoutException("t")))).isFalse();
    }

    @Test
    void invalidAnswerIsNotTransient() {
        assertThat(ModelErrors.isTransient(new RuntimeException("agent", new OutputGuardrailException("invalid"))))
                .isFalse();
    }

    @Test
    void timeoutOrInvalidAnswerWinsOverTransientCause() {
        assertThat(ModelErrors.isTransient(new RuntimeException(new OutputGuardrailException("invalid",
                new RateLimitException("slow down"))))).isFalse();
        assertThat(ModelErrors.isTransient(new RateLimitException("slow down",
                new HttpTimeoutException("t")))).isFalse();
        assertThat(ModelErrors.isTransient(new RuntimeException(new RuntimeException(new RuntimeException(
                new OutputGuardrailException("invalid")))))).isFalse();
    }

    @Test
    void otherFailuresAreNotTransient() {
        assertThat(ModelErrors.isTransient(new IllegalArgumentException("cannot be mapped"))).isFalse();
        assertThat(ModelErrors.isTransient(new RuntimeException("step"))).isFalse();
    }
}
