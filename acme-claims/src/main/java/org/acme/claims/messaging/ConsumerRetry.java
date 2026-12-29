package org.acme.claims.messaging;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.PersistenceException;
import org.hibernate.HibernateException;
import org.jboss.logging.Logger;

import java.sql.SQLException;

/**
 * Runs the work of a Kafka consumer again when it fails with a database error. Any other failure is thrown at the
 * first attempt, so the message goes to the dead-letter topic.
 */
@ApplicationScoped
public class ConsumerRetry {

    private static final Logger LOG = Logger.getLogger(ConsumerRetry.class);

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
        int attempt = 1;
        while (true) {
            try {
                work.run();
                return;
            } catch (RuntimeException e) {
                if (attempt >= config.maxAttempts() || !isDatabaseError(e)) {
                    throw e;
                }
                LOG.warnf("Database error (%s) at attempt %d of %d, trying again", e.getClass().getSimpleName(),
                        attempt, config.maxAttempts());
                pause(e);
                attempt++;
            }
        }
    }

    private void pause(RuntimeException failure) {
        try {
            Thread.sleep(config.delay());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            failure.addSuppressed(interrupted);
            throw failure;
        }
    }

    private static boolean isDatabaseError(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof SQLException || t instanceof PersistenceException || t instanceof HibernateException) {
                return true;
            }
        }
        return false;
    }
}
