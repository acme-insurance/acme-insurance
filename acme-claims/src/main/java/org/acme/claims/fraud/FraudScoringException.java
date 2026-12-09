package org.acme.claims.fraud;

/**
 * Raised when a claim cannot be scored: the model timed out, failed, or answered something unusable.
 */
public class FraudScoringException extends RuntimeException {

    /**
     * Creates the exception with a message.
     *
     * @param message what went wrong
     */
    public FraudScoringException(String message) {
        super(message);
    }

    /**
     * Creates the exception with a message and a cause.
     *
     * @param message what went wrong
     * @param cause the underlying failure
     */
    public FraudScoringException(String message, Throwable cause) {
        super(message, cause);
    }
}
