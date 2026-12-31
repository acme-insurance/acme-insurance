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
import java.util.concurrent.Callable;

import org.acme.audit.AgentCall;
import org.acme.audit.AuditChainCheck;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.llm.LlmConfig;
import org.junit.jupiter.api.Test;

import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig;
import io.micrometer.core.instrument.distribution.pause.PauseDetector;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.interceptor.InvocationContext;
import tools.jackson.databind.json.JsonMapper;

/**
 * Unit test of a metrics failure in the interceptor: no application is needed.
 */
class AuditedAgentCallMetricsFailureTest {

    private final List<String> recorded = new ArrayList<>();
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
    }, agent -> "v1", JsonMapper.builder().build(), new AgentCallLimiter(new TestAgentCallConfig(1)),
            new AgentCallMetrics(new ThrowingRegistry()));

    /**
     * A registry that fails when a timer is registered, like a meter registration conflict.
     */
    private static class ThrowingRegistry extends SimpleMeterRegistry {
        @Override
        protected Timer newTimer(Meter.Id id, DistributionStatisticConfig config, PauseDetector detector) {
            throw new IllegalArgumentException("meter conflict");
        }
    }

    private Object call(Callable<Object> proceed) throws Exception {
        Method method = TestAgent.class.getMethod("repeat", String.class, String.class);
        InvocationContext context = (InvocationContext) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] { InvocationContext.class }, (proxy, m, args) -> {
                    return switch (m.getName()) {
                        case "getMethod" -> method;
                        case "getParameters" -> new Object[] { "claim-1", "hello" };
                        case "proceed" -> proceed.call();
                        default -> throw new UnsupportedOperationException(m.getName());
                    };
                });
        return interceptor.around(context);
    }

    @Test
    void ac1KeepsTheAuditEntryAndTheAnswerWhenMetricsFail() throws Exception {
        Object answer = call(() -> "answer");

        assertThat(answer).isEqualTo("answer");
        assertThat(recorded).hasSize(1);
    }

    @Test
    void ac2KeepsTheAuditEntryAndTheCallFailureWhenMetricsFail() {
        assertThatThrownBy(() -> call(() -> {
            throw new IllegalStateException("boom");
        })).isInstanceOf(AgentCallException.class).hasMessage(AuditedAgentCallInterceptor.CALL_FAILED);

        assertThat(recorded).hasSize(1);
        assertThat(recorded.getFirst()).contains(AuditedAgentCallInterceptor.FAILED_REASON);
    }
}
