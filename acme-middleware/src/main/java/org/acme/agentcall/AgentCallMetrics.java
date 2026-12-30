package org.acme.agentcall;

import org.acme.tokenusage.TokenUsageDetails;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Records the tokens and the duration of agent calls in Micrometer meters (ADR 0016). Meters carry the agent and the
 * requested model, never a prompt, an answer or a tool argument.
 */
@ApplicationScoped
public class AgentCallMetrics {

    private final MeterRegistry registry;

    /**
     * Creates the recorder.
     *
     * @param registry where the meters are registered
     */
    public AgentCallMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    /**
     * Records one finished call.
     *
     * @param agent the simple name of the AI Service interface
     * @param model the requested model name
     * @param durationNanos the duration of the call
     * @param usage the tokens of the call, {@code null} when none were reported
     * @param failed whether the call failed
     */
    void record(String agent, String model, long durationNanos, TokenUsageDetails usage, boolean failed) {
        throw new UnsupportedOperationException();
    }
}
