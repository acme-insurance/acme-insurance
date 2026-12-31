package org.acme.agentcall;

import java.util.concurrent.TimeUnit;

import org.acme.tokenusage.TokenUsageDetails;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

/**
 * Records the tokens and the duration of agent calls in Micrometer meters (ADR 0016). Meters carry the agent and the
 * requested model, never a prompt, an answer or a tool argument.
 */
@ApplicationScoped
public class AgentCallMetrics {

    static final String DURATION = "acme.agent.call.duration";
    static final String SHED = "acme.agent.call.shed";
    static final String TOKENS = "acme.agent.call.tokens";

    private final MeterRegistry registry;

    /**
     * Creates the recorder. An application without a Micrometer registry records nothing.
     *
     * @param registries the registry of the application, when it has one
     */
    @Inject
    public AgentCallMetrics(Instance<MeterRegistry> registries) {
        this(registries.isResolvable() ? registries.get() : null);
    }

    AgentCallMetrics(MeterRegistry registry) {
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
        if (registry == null) {
            return;
        }
        String outcome = failed ? "failure" : "success";
        Timer.builder(DURATION).description("Duration of an agent call").tag("agent", agent).tag("model", model)
                .tag("outcome", outcome).register(registry).record(durationNanos, TimeUnit.NANOSECONDS);
        if (!failed && usage != null) {
            count(agent, model, "input", usage.inputTokens());
            count(agent, model, "output", usage.outputTokens());
        }
    }

    /**
     * Records one call shed by a limit. A shed call never ran: it has no duration and no tokens.
     *
     * @param agent the simple name of the AI Service interface
     * @param model the requested model name
     */
    void recordShed(String agent, String model) {
        if (registry == null) {
            return;
        }
        Counter.builder(SHED).description("Agent calls shed by a limit").tag("agent", agent).tag("model", model)
                .register(registry).increment();
    }

    private void count(String agent, String model, String type, Integer tokens) {
        if (tokens != null) {
            Counter.builder(TOKENS).description("Tokens of agent calls").baseUnit("tokens").tag("agent", agent)
                    .tag("model", model).tag("type", type).register(registry).increment(tokens);
        }
    }
}
