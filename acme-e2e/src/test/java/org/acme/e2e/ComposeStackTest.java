package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Tests the timeout of the Compose calls without Docker, with plain shell commands.
 */
class ComposeStackTest {

    @AfterEach
    void clearProperty() {
        System.clearProperty(ComposeStack.TIMEOUT_PROPERTY);
    }

    /**
     * AC1.
     */
    @Test
    void aCommandThatOutlivesTheTimeoutIsDestroyedAndReported() {
        Duration timeout = Duration.ofMillis(300);
        assertThatThrownBy(() -> ComposeStack.run(timeout, Map.of(), List.of("sleep", "30")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("sleep 30")
                .hasMessageContaining(timeout.toString());
    }

    /**
     * AC2.
     */
    @Test
    void aCommandThatExitsZeroInTimeReturns() {
        assertThatCode(() -> ComposeStack.run(Duration.ofSeconds(10), Map.of(), List.of("true"))).doesNotThrowAnyException();
    }

    /**
     * AC3.
     */
    @Test
    void upDefaultsToTenMinutes() {
        assertThat(ComposeStack.upTimeout()).isEqualTo(Duration.ofMinutes(10));
    }

    /**
     * AC4.
     */
    @Test
    void restartAndDownDefaultToTheShorterConstant() {
        assertThat(ComposeStack.shortTimeout()).isEqualTo(ComposeStack.SHORT_TIMEOUT).isLessThan(ComposeStack.UP_TIMEOUT);
    }

    /**
     * AC5.
     */
    @Test
    void theSystemPropertyOverridesEveryTimeout() {
        System.setProperty(ComposeStack.TIMEOUT_PROPERTY, "PT42S");
        assertThat(ComposeStack.upTimeout()).isEqualTo(Duration.ofSeconds(42));
        assertThat(ComposeStack.shortTimeout()).isEqualTo(Duration.ofSeconds(42));
    }
}
