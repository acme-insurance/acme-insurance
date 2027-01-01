package org.acme.agentcall;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;

import org.acme.audit.AuditLog;
import org.acme.llm.AgentModelScope;
import org.acme.llm.LlmConfig;
import org.acme.promptversion.PromptVersions;
import org.acme.tokenusage.TokenUsageDetails;
import org.acme.tokenusage.TokenUsageScope;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import jakarta.interceptor.AroundInvoke;
import jakarta.interceptor.Interceptor;
import jakarta.interceptor.InvocationContext;
import org.jboss.logging.Logger;
import tools.jackson.databind.ObjectMapper;

/**
 * Records the calls of the methods marked {@link AuditedAgentCall} (ADR 0014). It runs outside Fault Tolerance, so a
 * timeout is recorded too. Every failure leaves as an {@link AgentCallException}.
 */
@AuditedAgentCall
@Interceptor
@jakarta.annotation.Priority(Interceptor.Priority.PLATFORM_AFTER)
public class AuditedAgentCallInterceptor {

    private static final Logger LOG = Logger.getLogger(AuditedAgentCallInterceptor.class);

    static final String ACTION = "agent-call";
    static final String FAILED_REASON = "The model call failed or timed out";
    static final String CALL_FAILED = "The agent call failed";
    static final String SHED = "The agent call was shed";
    static final String NOT_RECORDED = "The agent call could not be recorded in the audit log";

    private record Failure(String failed) {
    }

    private record Shed(boolean shed) {
    }

    private record Details(String model, String servedModel, String promptVersion, Object input, Object output,
            long durationMs, TokenUsageDetails tokenUsage, String traceId) {
    }

    private final AuditLog auditLog;
    private final LlmConfig config;
    private final PromptVersions promptVersions;
    private final ObjectMapper mapper;
    private final AgentCallLimiter limiter;
    private final AgentCallMetrics metrics;

    /**
     * Creates the interceptor.
     *
     * @param auditLog where the calls are recorded
     * @param config LLM configuration, for the model name when the request does not name one
     * @param promptVersions computes the prompt version of the agent
     * @param mapper writes the details of the audit entry
     * @param limiter limits the calls that run at the same time
     * @param metrics records the tokens and the duration of the calls
     */
    public AuditedAgentCallInterceptor(AuditLog auditLog, LlmConfig config, PromptVersions promptVersions,
            ObjectMapper mapper, AgentCallLimiter limiter,
            AgentCallMetrics metrics) {
        this.auditLog = auditLog;
        this.config = config;
        this.promptVersions = promptVersions;
        this.mapper = mapper;
        this.limiter = limiter;
        this.metrics = metrics;
    }

    /**
     * Calls the agent, records the call and returns the answer.
     *
     * @param context the intercepted call
     * @return the answer of the agent
     * @throws AgentCallException when the call failed or could not be recorded
     */
    @AroundInvoke
    Object around(InvocationContext context) {
        Method method = agentMethod(context.getMethod());
        Parameter[] parameters = method.getParameters();
        Object[] arguments = context.getParameters();
        String subject = subjectOf(method, parameters, arguments);
        Object input = inputOf(parameters, arguments);
        try (TokenUsageScope tokens = TokenUsageScope.open();
                AgentModelScope scope = AgentModelScope.open(modelOf(method))) {
            long start = System.nanoTime();
            boolean slot = false;
            Object answer;
            boolean low = priorityOf(method, context) == Priority.LOW;
            if (low) {
                // A low-priority call never waits: it takes a slot now or it is shed.
                shedUnlessSlot(method, subject, input, start, tokens);
                slot = true;
            }
            try {
                // The wait for a slot comes before the Fault Tolerance timeout and the duration start.
                if (!low) {
                    limiter.acquire();
                    slot = true;
                }
                start = System.nanoTime();
                answer = context.proceed();
            } catch (InterruptedException e) {
                try {
                    record(method, subject, input, new Failure(FAILED_REASON), start, tokens, true);
                } finally {
                    // Catching the exception cleared the flag: set it again for the caller.
                    Thread.currentThread().interrupt();
                }
                throw new AgentCallException(CALL_FAILED, e);
            } catch (Exception e) {
                record(method, subject, input, new Failure(FAILED_REASON), start, tokens, true);
                throw new AgentCallException(CALL_FAILED, e);
            } finally {
                if (slot) {
                    if (low) {
                        limiter.releaseLow();
                    } else {
                        limiter.release();
                    }
                }
            }
            record(method, subject, input, answer, start, tokens, false);
            return answer;
        }
    }

    /**
     * Takes a slot without waiting, or records the call as shed and raises the exception.
     */
    private void shedUnlessSlot(Method method, String subject, Object input, long start, TokenUsageScope tokens) {
        if (!limiter.tryAcquireLow()) {
            record(method, subject, input, new Shed(true), start, tokens, true);
            throw new AgentCallShedException(SHED);
        }
    }

    /**
     * The priority of the call, from the annotation on the method or on the type.
     */
    private static Priority priorityOf(Method method, InvocationContext context) {
        AuditedAgentCall annotation = method.getAnnotation(AuditedAgentCall.class);
        if (annotation == null) {
            annotation = method.getDeclaringClass().getAnnotation(AuditedAgentCall.class);
        }
        if (annotation == null) {
            annotation = context.getMethod().getAnnotation(AuditedAgentCall.class);
        }
        return annotation == null ? Priority.NORMAL : annotation.priority();
    }

    /**
     * Records the call. The exception of a failed write carries no message of the model or of the log.
     */
    private void record(Method method, String subject, Object input, Object output, long startNanos,
            TokenUsageScope tokens, boolean failed) {
        try {
            Class<?> agent = method.getDeclaringClass();
            String model = tokens.requestedModel() != null ? tokens.requestedModel() : modelOf(method);
            long durationNanos = System.nanoTime() - startNanos;
            long durationMs = Duration.ofNanos(durationNanos).toMillis();
            recordMetrics(agent, model, durationNanos, tokens, failed, output instanceof Shed);
            String details = mapper.writeValueAsString(new Details(model, tokens.servedModel(),
                    promptVersions.of(agent), input, output, durationMs, tokens.usage(), currentTraceId()));
            auditLog.record(subject, agent.getSimpleName(), ACTION, details);
        } catch (RuntimeException e) {
            throw new AgentCallException(NOT_RECORDED);
        }
    }

    /**
     * Records the meters. A metrics error is logged and goes no further: the audit entry matters more.
     */
    private void recordMetrics(Class<?> agent, String model, long durationNanos, TokenUsageScope tokens,
            boolean failed, boolean shed) {
        try {
            if (shed) {
                metrics.recordShed(agent.getSimpleName(), model);
            } else {
                metrics.record(agent.getSimpleName(), model, durationNanos, tokens.usage(), failed);
            }
        } catch (RuntimeException e) {
            LOG.warnf(e, "The metrics of an agent call of %s could not be recorded", agent.getSimpleName());
        }
    }

    /**
     * The id of the current trace, or null outside any trace.
     */
    private static String currentTraceId() {
        SpanContext context = Span.current().getSpanContext();
        return context.isValid() ? context.getTraceId() : null;
    }

    /**
     * The model of the agent: its own setting, or the default model.
     */
    private String modelOf(Method method) {
        return config.models().getOrDefault(method.getDeclaringClass().getSimpleName(), config.modelName());
    }

    /**
     * Finds the method on the AI Service interface. The call arrives on the generated class, which has no
     * parameter annotations.
     */
    private static Method agentMethod(Method invoked) {
        Deque<Class<?>> types = new ArrayDeque<>();
        types.add(invoked.getDeclaringClass());
        while (!types.isEmpty()) {
            Class<?> type = types.poll();
            if (type.isInterface()) {
                try {
                    return type.getDeclaredMethod(invoked.getName(), invoked.getParameterTypes());
                } catch (NoSuchMethodException e) {
                    // Not declared here: look in the parents.
                }
            }
            types.addAll(Arrays.asList(type.getInterfaces()));
            if (type.getSuperclass() != null) {
                types.add(type.getSuperclass());
            }
        }
        return invoked;
    }

    private static String subjectOf(Method method, Parameter[] parameters, Object[] arguments) {
        for (int i = 0; i < parameters.length; i++) {
            if (parameters[i].isAnnotationPresent(AuditSubject.class)) {
                return arguments[i] == null ? null : arguments[i].toString();
            }
        }
        throw new IllegalStateException(method + " is an audited agent call without an @AuditSubject parameter");
    }

    /**
     * The recorded input: the single remaining argument, or all of them by name.
     */
    private static Object inputOf(Parameter[] parameters, Object[] arguments) {
        Map<String, Object> input = new LinkedHashMap<>();
        for (int i = 0; i < parameters.length; i++) {
            if (!parameters[i].isAnnotationPresent(AuditSubject.class)
                    && !parameters[i].isAnnotationPresent(NotAudited.class)) {
                input.put(parameters[i].getName(), arguments[i]);
            }
        }
        return input.size() == 1 ? input.values().iterator().next() : input;
    }
}
