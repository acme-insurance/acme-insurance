package org.acme.pricing.llm;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LlmTimeoutCheckTest {

    private record Config(Duration timeout, int callTimeout, String modelName) implements LlmConfig {
    }

    @Test
    void aCallTimeoutLowerThanTwiceTheModelTimeoutNamesBothKeys() {
        LlmConfig config = new Config(Duration.ofSeconds(30), 59, "m");

        assertThatThrownBy(() -> LlmTimeoutCheck.check(config)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("acme.llm.call-timeout").hasMessageContaining("acme.llm.timeout");
    }

    @Test
    void aCallTimeoutOfTwiceTheModelTimeoutIsAccepted() {
        LlmConfig config = new Config(Duration.ofSeconds(30), 60, "m");

        assertThatCode(() -> LlmTimeoutCheck.check(config)).doesNotThrowAnyException();
    }
}
