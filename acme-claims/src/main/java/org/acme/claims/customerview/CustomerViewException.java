package org.acme.claims.customerview;

/**
 * Raised when a customer view cannot be built: the model timed out, failed, or answered something unusable.
 */
public class CustomerViewException extends RuntimeException {

    /**
     * Creates the exception with a message.
     *
     * @param message what went wrong
     */
    public CustomerViewException(String message) {
        super(message);
    }

    /**
     * Creates the exception with a message and a cause.
     *
     * @param message what went wrong
     * @param cause the underlying failure
     */
    public CustomerViewException(String message, Throwable cause) {
        super(message, cause);
    }
}
