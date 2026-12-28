package org.acme.agentcall;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AgentCallLimiterConfigTest {

    @Test
    void ac5ALimitOfZeroFailsAndNamesTheSetting() {
        assertThatThrownBy(() -> new AgentCallLimiter(() -> 0)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("acme.agents.max-parallel-calls");
    }

    @Test
    void ac5ALimitOfOneIsAccepted() {
        assertThatCode(() -> new AgentCallLimiter(() -> 1)).doesNotThrowAnyException();
    }
}
