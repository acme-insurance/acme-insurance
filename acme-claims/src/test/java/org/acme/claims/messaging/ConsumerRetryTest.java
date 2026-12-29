package org.acme.claims.messaging;

import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Only a database error is tried again, and only up to the configured number of attempts.
 */
class ConsumerRetryTest {

    record Settings(int maxAttempts, Duration delay) implements ConsumerRetryConfig {
    }

    private final ConsumerRetry retry = new ConsumerRetry(new Settings(3, Duration.ZERO));

    @Test
    void aDatabaseErrorThatPassesIsTriedAgain() {
        AtomicInteger calls = new AtomicInteger();

        retry.run(() -> {
            if (calls.incrementAndGet() == 1) {
                throw new PersistenceException("database is down");
            }
        });

        assertThat(calls).hasValue(2);
    }

    @Test
    void aDatabaseErrorBehindAnotherExceptionIsTriedAgain() {
        AtomicInteger calls = new AtomicInteger();

        retry.run(() -> {
            if (calls.incrementAndGet() == 1) {
                throw new IllegalStateException("wrapped", new RuntimeException(new SQLException("connection lost")));
            }
        });

        assertThat(calls).hasValue(2);
    }

    @Test
    void aDatabaseErrorThatStaysIsThrownAfterTheConfiguredAttempts() {
        AtomicInteger calls = new AtomicInteger();

        assertThatThrownBy(() -> retry.run(() -> {
            calls.incrementAndGet();
            throw new PersistenceException("database is down");
        })).isInstanceOf(PersistenceException.class);

        assertThat(calls).hasValue(3);
    }

    @Test
    void aFailureThatIsNotADatabaseErrorIsThrownAtTheFirstAttempt() {
        AtomicInteger calls = new AtomicInteger();

        assertThatThrownBy(() -> retry.run(() -> {
            calls.incrementAndGet();
            throw new IllegalArgumentException("Missing outbox-id header");
        })).isInstanceOf(IllegalArgumentException.class);

        assertThat(calls).hasValue(1);
    }

    @Test
    void workThatSucceedsRunsOnce() {
        AtomicInteger calls = new AtomicInteger();

        retry.run(calls::incrementAndGet);

        assertThat(calls).hasValue(1);
    }
}
