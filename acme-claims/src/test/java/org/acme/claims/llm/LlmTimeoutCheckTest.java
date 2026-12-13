package org.acme.claims.llm;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LlmTimeoutCheckTest {

    @Test
    void ac4ACallTimeoutLowerThanTwiceTheModelTimeoutNamesBothKeys() {
        LlmConfig config = new TestLlmConfig(Duration.ofSeconds(30), 59, "m");

        assertThatThrownBy(() -> LlmTimeoutCheck.check(config)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("acme.llm.call-timeout").hasMessageContaining("acme.llm.timeout");
    }

    @Test
    void ac4ACallTimeoutOfTwiceTheModelTimeoutIsAccepted() {
        LlmConfig config = new TestLlmConfig(Duration.ofSeconds(30), 60, "m");

        assertThatCode(() -> LlmTimeoutCheck.check(config)).doesNotThrowAnyException();
    }
}
