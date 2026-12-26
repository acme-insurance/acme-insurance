package org.acme.agentcall;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.interceptor.InterceptorBinding;

/**
 * Marks an AI Service method whose calls are recorded in the audit log (ADR 0014). Every call is recorded, failed
 * or not, and every failure is raised as an {@link AgentCallException}. One parameter must be marked
 * {@link AuditSubject}.
 */
@InterceptorBinding
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ ElementType.METHOD, ElementType.TYPE })
public @interface AuditedAgentCall {
}
