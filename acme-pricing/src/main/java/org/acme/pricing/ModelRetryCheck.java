package org.acme.pricing;

import java.time.Duration;

/**
 * Checks at startup that the age limit of {@code claim-approved} covers every attempt of the risk agent.
 */
public final class ModelRetryCheck {

    private ModelRetryCheck() {
    }

    /**
     * Fails when the age limit is not above {@code maxAttempts} calls of {@code callTimeout} plus the pauses.
     *
     * @param maxAttempts the attempts, the first one included
     * @param delay the pause between two attempts
     * @param callTimeout the budget of one agent call
     * @param ageLimit the age limit of the unprocessed records of the channel
     * @throws IllegalStateException naming the settings, when the limit is too low
     */
    public static void check(int maxAttempts, Duration delay, Duration callTimeout, Duration ageLimit) {
        throw new UnsupportedOperationException();
    }
}
