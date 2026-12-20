package org.acme.claims;

import dev.langchain4j.exception.InternalServerException;
import dev.langchain4j.exception.RateLimitException;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;

/**
 * Rules of the retry of an assessment: which failures are transient and how long to wait before the next attempt.
 */
public final class AssessmentRetry {

    private static final int MAX_DEPTH = 20;

    private AssessmentRetry() {
    }

    /**
     * Tells whether a failed step failed for a transient reason: a rate limit, a server error or a connection
     * failure of the model, found in the cause chain. A timeout is never transient.
     *
     * @param failure the exception caught at the failed step
     * @return {@code true} when the whole assessment is worth trying again later
     */
    public static boolean isTransient(Throwable failure) {
        boolean transientCause = false;
        int depth = 0;
        for (Throwable cause = failure; cause != null && depth < MAX_DEPTH; cause = cause.getCause(), depth++) {
            if (isTimeout(cause)) {
                return false;
            }
            transientCause |= cause instanceof RateLimitException || cause instanceof InternalServerException
                    || cause instanceof IOException;
        }
        return transientCause;
    }

    private static boolean isTimeout(Throwable cause) {
        return cause instanceof dev.langchain4j.exception.TimeoutException
                || cause instanceof org.eclipse.microprofile.faulttolerance.exceptions.TimeoutException
                || cause instanceof HttpTimeoutException || cause instanceof InterruptedIOException;
    }

    /**
     * Computes the wait after a failed attempt: the base delay after the first, doubled after each further one.
     *
     * @param baseDelay the delay after the first attempt
     * @param attempts the number of assessments made so far, at least 1
     * @return the time to wait before the next attempt
     */
    public static Duration delayAfter(Duration baseDelay, int attempts) {
        return baseDelay.multipliedBy(1L << Math.min(Math.max(attempts - 1, 0), 20));
    }
}
