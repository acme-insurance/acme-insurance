package org.acme.crm.retention;

import io.quarkus.narayana.jta.QuarkusTransaction;

import java.time.Instant;
import java.util.UUID;

/**
 * Creates and removes retention tasks directly in the database, for the page size tests.
 */
final class RetentionTaskPageTestSupport {

    private RetentionTaskPageTestSupport() {
    }

    static void replaceTasksWith(int count) {
        QuarkusTransaction.requiringNew().run(() -> {
            RetentionTaskEntity.deleteAll();
            Instant start = Instant.parse("2020-01-01T00:00:00Z");
            for (int i = 0; i < count; i++) {
                RetentionTaskEntity task = new RetentionTaskEntity();
                task.customerId = "C-page-" + i;
                task.claimId = UUID.randomUUID();
                task.reason = "page test";
                task.createdAt = start.plusSeconds(i);
                task.status = RetentionTaskStatus.OPEN;
                task.persist();
            }
        });
    }
}
