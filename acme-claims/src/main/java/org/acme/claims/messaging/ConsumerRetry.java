package org.acme.claims.messaging;

import jakarta.enterprise.context.ApplicationScoped;

/**
 * Runs the work of a Kafka consumer again when it fails with a database error. Any other failure is thrown at the
 * first attempt, so the message goes to the dead-letter topic.
 */
@ApplicationScoped
public class ConsumerRetry {

    private final ConsumerRetryConfig config;

    public ConsumerRetry(ConsumerRetryConfig config) {
        this.config = config;
    }

    /**
     * Runs the work, and runs it again after a database error, up to {@code max-attempts} times in all.
     *
     * @param work the work of the consumer, which can run more than once
     */
    public void run(Runnable work) {
        throw new UnsupportedOperationException("Not implemented");
    }
}
