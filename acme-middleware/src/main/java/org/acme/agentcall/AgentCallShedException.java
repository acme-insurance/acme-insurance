package org.acme.agentcall;

/**
 * Raised when a low-priority agent call is shed: the model was not called.
 */
public class AgentCallShedException extends AgentCallException {

    /**
     * Creates the exception.
     *
     * @param message a fixed message
     */
    public AgentCallShedException(String message) {
        super(message);
    }
}
