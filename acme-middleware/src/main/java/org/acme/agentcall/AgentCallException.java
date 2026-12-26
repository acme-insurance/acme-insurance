package org.acme.agentcall;

/**
 * Raised by an {@link AuditedAgentCall} method when the call failed, timed out, or could not be recorded. The
 * message is fixed: it holds nothing of the model or of the audit log.
 */
public class AgentCallException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param message a fixed message
     */
    public AgentCallException(String message) {
        super(message);
    }

    /**
     * Creates the exception with a cause.
     *
     * @param message a fixed message
     * @param cause the failure of the model call
     */
    public AgentCallException(String message, Throwable cause) {
        super(message, cause);
    }
}
