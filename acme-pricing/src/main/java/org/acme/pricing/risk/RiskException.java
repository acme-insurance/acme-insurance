package org.acme.pricing.risk;

/**
 * Raised when a risk cannot be rated: the model timed out, failed, or answered something unusable, or the call could
 * not be recorded.
 */
public class RiskException extends RuntimeException {

    /**
     * Creates the exception with a message.
     *
     * @param message what went wrong
     */
    public RiskException(String message) {
        super(message);
    }

    /**
     * Creates the exception with a message and a cause.
     *
     * @param message what went wrong
     * @param cause the underlying failure
     */
    public RiskException(String message, Throwable cause) {
        super(message, cause);
    }
}
