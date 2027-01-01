package org.acme.agentcall;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class AgentCallMetricsShedTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final AgentCallMetrics metrics = new AgentCallMetrics(registry);

    @Test
    void ac1AShedCallIncrementsTheShedCounterAndLeavesTheTimerAlone() {
        metrics.recordShed("FraudAgent", "gpt-test");
        metrics.recordShed("FraudAgent", "gpt-test");

        assertThat(registry.get("acme.agent.call.shed").tag("agent", "FraudAgent").tag("model", "gpt-test")
                .counter().count()).isEqualTo(2);
        assertThat(registry.find("acme.agent.call.duration").timers()).isEmpty();
    }

    @Test
    void ac2ACallThatRanIsRecordedAsBefore() {
        metrics.record("FraudAgent", "gpt-test", 5_000_000L, null, false);
        metrics.record("FraudAgent", "gpt-test", 7_000_000L, null, true);

        assertThat(registry.get("acme.agent.call.duration").tag("outcome", "success").timer()
                .count()).isEqualTo(1);
        assertThat(registry.get("acme.agent.call.duration").tag("outcome", "failure").timer()
                .totalTime(TimeUnit.NANOSECONDS)).isEqualTo(7_000_000L);
        assertThat(registry.find("acme.agent.call.shed").counters()).isEmpty();
    }
}
