package org.acme.outbox;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;

/**
 * Outbox stored in PostgreSQL through {@link OutboxEntity}.
 */
@ApplicationScoped
public class PersistentOutbox implements Outbox {

    @Override
    public void add(String type, String payload) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<OutboxEvent> list() {
        throw new UnsupportedOperationException();
    }
}
