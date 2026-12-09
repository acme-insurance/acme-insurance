package org.acme.claims.damage;

/**
 * Raised when damage cannot be assessed: the model timed out, failed, or answered something unusable.
 */
public class DamageAssessmentException extends RuntimeException {

    /**
     * Creates the exception with a message.
     *
     * @param message what went wrong
     */
    public DamageAssessmentException(String message) {
        super(message);
    }

    /**
     * Creates the exception with a message and a cause.
     *
     * @param message what went wrong
     * @param cause the underlying failure
     */
    public DamageAssessmentException(String message, Throwable cause) {
        super(message, cause);
    }
}
