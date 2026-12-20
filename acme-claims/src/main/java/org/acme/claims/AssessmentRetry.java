package org.acme.claims;

import java.time.Duration;

/**
 * Rules of the retry of an assessment: which failures are transient and how long to wait before the next attempt.
 */
public final class AssessmentRetry {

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
        throw new UnsupportedOperationException("Not implemented yet");
    }

    /**
     * Computes the wait after a failed attempt: the base delay after the first, doubled after each further one.
     *
     * @param baseDelay the delay after the first attempt
     * @param attempts the number of assessments made so far, at least 1
     * @return the time to wait before the next attempt
     */
    public static Duration delayAfter(Duration baseDelay, int attempts) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
