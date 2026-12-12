package org.acme.outbox;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Outbox stored in PostgreSQL through {@link OutboxEntity}.
 */
@ApplicationScoped
public class PersistentOutbox implements Outbox {

    /**
     * Maximum length of an event type, the length of the database column.
     */
    static final int MAX_TYPE_LENGTH = 200;

    @Override
    @Transactional
    public void add(String type, String payload) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(payload, "payload");
        if (type.length() > MAX_TYPE_LENGTH) {
            throw new IllegalArgumentException(
                    "type is longer than the limit of " + MAX_TYPE_LENGTH + " characters");
        }
        OutboxEntity row = new OutboxEntity();
        row.type = type;
        row.payload = payload;
        row.createdAt = Instant.now();
        row.persist();
    }

    @Override
    @Transactional
    public List<OutboxEvent> list() {
        return OutboxEntity.listInsertionOrder().stream()
                .map(row -> new OutboxEvent(row.type, row.payload, row.createdAt))
                .toList();
    }
}
