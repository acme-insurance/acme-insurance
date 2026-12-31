package org.acme.pricing.usage;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.acme.api.claims.IncidentType;
import org.acme.llm.LlmConfig;
import org.acme.llm.StubChatModel;
import org.acme.pricing.risk.RiskAgent;
import org.acme.pricing.risk.RiskFacts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;

/**
 * A Pricing agent call on a stub chat model: the tokens and the duration in the Micrometer registry (ADR 0016).
 */
@QuarkusTest
class AgentCallMetricsTest {

    private static final RiskFacts MARIE = new RiskFacts(IncidentType.HAIL, "FR-IDF", 12, new BigDecimal("48000.00"),
            1);

    @Inject
    RiskAgent agent;
    @Inject
    StubChatModel model;
    @Inject
    SimpleMeterRegistry registry;
    @Inject
    LlmConfig config;

    @BeforeEach
    void programTheModel() {
        model.reset();
    }

    @AfterEach
    void resetModel() {
        model.reset();
    }

    private double tokens(String type) {
        return registry.find("acme.agent.call.tokens").tag("model", config.modelName()).tag("type", type).counters()
                .stream().mapToDouble(c -> c.count()).sum();
    }

    private long calls() {
        return registry.find("acme.agent.call.duration").tag("model", config.modelName()).timers().stream()
                .mapToLong(Timer::count).sum();
    }

    @Test
    void ac1TheRegistryHoldsTheTokensAndTheDurationTaggedWithTheModel() {
        model.reportTokens(100, 20);
        double inputBefore = tokens("input");
        double outputBefore = tokens("output");
        long callsBefore = calls();

        agent.assess("risk-metrics-" + UUID.randomUUID(), MARIE);

        assertThat(tokens("input") - inputBefore).isEqualTo(100);
        assertThat(tokens("output") - outputBefore).isEqualTo(20);
        assertThat(calls() - callsBefore).isEqualTo(1);
        assertThat(registry.find("acme.agent.call.duration").tag("model", config.modelName()).timers())
                .allSatisfy(t -> assertThat(t.totalTime(TimeUnit.NANOSECONDS)).isPositive());
    }
}
