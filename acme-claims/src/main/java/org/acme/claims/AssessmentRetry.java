package org.acme.claims;

import java.time.Duration;

/**
 * Rule of the retry of an assessment: how long to wait before the next attempt.
 */
public final class AssessmentRetry {

    private AssessmentRetry() {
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
