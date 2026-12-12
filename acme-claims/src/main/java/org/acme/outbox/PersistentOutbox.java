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

    @Override
    @Transactional
    public void add(String type, String payload) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(payload, "payload");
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
                .map(row -> new OutboxEvent(0L, row.type, row.payload, row.createdAt))
                .toList();
    }

    @Override
    @Transactional
    public List<OutboxEvent> list(int limit) {
        throw new UnsupportedOperationException();
    }
}
