package org.acme.crm.offer;

/**
 * Raised when an offer cannot be written: the model timed out or failed, or the call could not be recorded.
 */
public class HailOfferException extends RuntimeException {

    /**
     * Creates the exception with a message.
     *
     * @param message what went wrong
     */
    public HailOfferException(String message) {
        super(message);
    }

    /**
     * Creates the exception with a message and a cause.
     *
     * @param message what went wrong
     * @param cause the underlying failure
     */
    public HailOfferException(String message, Throwable cause) {
        super(message, cause);
    }
}
