package org.acme.crm.retention;

import io.quarkus.narayana.jta.QuarkusTransaction;

import java.time.Instant;
import java.util.UUID;
import java.util.function.IntFunction;

/**
 * Creates and removes retention tasks directly in the database, for the page size tests.
 */
final class RetentionTaskPageTestSupport {

    private RetentionTaskPageTestSupport() {
    }

    static void replaceTasksWith(int count) {
        replace(count, i -> Instant.parse("2020-01-01T00:00:00Z").plusSeconds(i));
    }

    static void replaceTasksWithSameInstant(int count) {
        replace(count, i -> Instant.parse("2020-01-01T00:00:00Z"));
    }

    private static void replace(int count, IntFunction<Instant> createdAt) {
        QuarkusTransaction.requiringNew().run(() -> {
            RetentionTaskEntity.deleteAll();
            for (int i = 0; i < count; i++) {
                RetentionTaskEntity task = new RetentionTaskEntity();
                task.customerId = "C-page-" + i;
                task.claimId = UUID.randomUUID();
                task.reason = "page test";
                task.createdAt = createdAt.apply(i);
                task.status = RetentionTaskStatus.OPEN;
                task.persist();
            }
        });
    }
}
