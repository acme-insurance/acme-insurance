package org.acme.agentcall;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.http.HttpTimeoutException;

import dev.langchain4j.exception.InternalServerException;
import dev.langchain4j.exception.RateLimitException;
import dev.langchain4j.guardrail.OutputGuardrailException;

/**
 * Rules to tell a transient model error from a final one.
 */
public final class ModelErrors {

    private static final int MAX_DEPTH = 20;

    private ModelErrors() {
    }

    /**
     * Tells whether a failed agent call failed for a transient reason: a rate limit, a server error or a connection
     * failure of the model, found in the cause chain. A timeout or an invalid answer anywhere in the cause chain
     * makes the error final, even when a transient cause is also there.
     *
     * @param failure the exception caught around the agent call
     * @return {@code true} when the call is worth trying again later
     */
    public static boolean isTransient(Throwable failure) {
        boolean transientCause = false;
        int depth = 0;
        for (Throwable cause = failure; cause != null && depth < MAX_DEPTH; cause = cause.getCause(), depth++) {
            if (isFinal(cause)) {
                return false;
            }
            transientCause |= cause instanceof RateLimitException || cause instanceof InternalServerException
                    || cause instanceof IOException;
        }
        return transientCause;
    }

    private static boolean isFinal(Throwable cause) {
        return cause instanceof dev.langchain4j.exception.TimeoutException
                || cause instanceof org.eclipse.microprofile.faulttolerance.exceptions.TimeoutException
                || cause instanceof HttpTimeoutException || cause instanceof InterruptedIOException
                || cause instanceof OutputGuardrailException;
    }
}
