package org.acme.claims.estimate;

/**
 * Raised when an estimate cannot be extracted: the model timed out, failed, or answered something unusable.
 */
public class EstimateExtractionException extends RuntimeException {

    /**
     * Creates the exception with a message.
     *
     * @param message what went wrong
     */
    public EstimateExtractionException(String message) {
        super(message);
    }

    /**
     * Creates the exception with a message and a cause.
     *
     * @param message what went wrong
     * @param cause the underlying failure
     */
    public EstimateExtractionException(String message, Throwable cause) {
        super(message, cause);
    }
}
