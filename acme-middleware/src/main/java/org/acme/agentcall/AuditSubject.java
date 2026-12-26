package org.acme.agentcall;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks the parameter of an {@link AuditedAgentCall} method that holds the audit subject, for example the claim id.
 * The value is the subject of the audit entry. It is not part of the recorded input, and the prompt must not use it.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.PARAMETER)
public @interface AuditSubject {
}
