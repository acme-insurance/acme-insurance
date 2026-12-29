package org.acme.agentcall;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import io.quarkus.runtime.StartupEvent;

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

    @Test
    void ac5StartupFailsWhenTheLimitIsZeroAndNamesTheSetting() {
        AgentCallLimitCheck check = new AgentCallLimitCheck(() -> 0);
        assertThatThrownBy(() -> check.onStart(new StartupEvent())).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("acme.agents.max-parallel-calls");
    }

    @Test
    void ac5StartupPassesWhenTheLimitIsOne() {
        AgentCallLimitCheck check = new AgentCallLimitCheck(() -> 1);
        assertThatCode(() -> check.onStart(new StartupEvent())).doesNotThrowAnyException();
    }
}
