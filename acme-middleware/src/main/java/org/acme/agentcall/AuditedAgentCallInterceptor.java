package org.acme.agentcall;

import jakarta.annotation.Priority;
import jakarta.interceptor.AroundInvoke;
import jakarta.interceptor.Interceptor;
import jakarta.interceptor.InvocationContext;

/**
 * Records the calls of the methods marked {@link AuditedAgentCall}.
 */
@AuditedAgentCall
@Interceptor
@Priority(Interceptor.Priority.PLATFORM_AFTER)
public class AuditedAgentCallInterceptor {

    @AroundInvoke
    Object around(InvocationContext context) throws Exception {
        throw new UnsupportedOperationException("Not implemented");
    }
}
