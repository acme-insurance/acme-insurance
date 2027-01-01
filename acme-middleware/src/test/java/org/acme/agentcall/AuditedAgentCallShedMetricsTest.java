package org.acme.agentcall;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Method;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.acme.audit.AgentCall;
import org.acme.audit.AuditChainCheck;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.llm.LlmConfig;
import org.junit.jupiter.api.Test;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.interceptor.InvocationContext;
import tools.jackson.databind.json.JsonMapper;

/**
 * Unit test of the metrics of a shed call, through the interceptor: no application is needed.
 */
class AuditedAgentCallShedMetricsTest {

    private final List<String> recorded = new ArrayList<>();
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final AgentCallLimiter limiter = new AgentCallLimiter(new TestAgentCallConfig(1));
    private final AuditedAgentCallInterceptor interceptor = new AuditedAgentCallInterceptor(new AuditLog() {
        @Override
        public void record(String subject, String actor, String action, String details) {
            recorded.add(details);
        }

        @Override
        public List<AuditEntry> entriesOf(String subject) {
            return List.of();
        }

        @Override
        public AuditChainCheck checkChain(String subject) {
            return new AuditChainCheck(Optional.empty(), List.of());
        }

        @Override
        public List<AgentCall> agentCalls(String actor, Instant from, Instant to, int limit) {
            return List.of();
        }
    }, new LlmConfig() {
        @Override
        public Duration timeout() {
            return Duration.ofSeconds(30);
        }

        @Override
        public int callTimeout() {
            return 60;
        }

        @Override
        public String modelName() {
            return "test-model";
        }

        @Override
        public Map<String, ModelPrice> prices() {
            return Map.of();
        }

        @Override
        public Optional<List<String>> checkedChannels() {
            return Optional.empty();
        }

        @Override
        public Map<String, String> models() {
            return Map.of();
        }
    }, agent -> "v1", JsonMapper.builder().build(), limiter, new AgentCallMetrics(registry));

    private Object callLowPriority() throws Exception {
        Method method = TestAgent.class.getMethod("repeatLowPriority", String.class, String.class);
        InvocationContext context = (InvocationContext) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] { InvocationContext.class }, (proxy, m, args) -> {
                    return switch (m.getName()) {
                        case "getMethod" -> method;
                        case "getParameters" -> new Object[] { "claim-1", "hello" };
                        case "proceed" -> throw new AssertionError("a shed call must not run");
                        default -> throw new UnsupportedOperationException(m.getName());
                    };
                });
        return interceptor.around(context);
    }

    @Test
    void ac1AShedCallThroughTheInterceptorCountsAsShedAndLeavesTheTimerAlone() throws Exception {
        limiter.acquire();
        try {
            assertThatThrownBy(this::callLowPriority).isInstanceOf(AgentCallShedException.class);
        } finally {
            limiter.release();
        }

        assertThat(registry.find(AgentCallMetrics.SHED).tag("agent", "TestAgent").tag("model", "test-model").counter())
                .isNotNull().satisfies(counter -> assertThat(counter.count()).isEqualTo(1.0));
        assertThat(registry.find(AgentCallMetrics.DURATION).timers()).isEmpty();
        assertThat(recorded).singleElement().satisfies(details -> assertThat(details).contains("\"shed\":true"));
    }
}
