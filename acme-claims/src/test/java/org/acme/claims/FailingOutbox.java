package org.acme.claims;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import org.acme.outbox.Outbox;
import org.acme.outbox.OutboxEvent;
import org.acme.outbox.PersistentOutbox;

import java.util.List;

/**
 * Test double for the outbox: it stores events like the real one, or fails on write when told to.
 */
@Alternative
@ApplicationScoped
public class FailingOutbox implements Outbox {

    private final PersistentOutbox delegate;
    private volatile boolean failing;

    public FailingOutbox(PersistentOutbox delegate) {
        this.delegate = delegate;
    }

    /**
     * Makes every write fail from now on.
     */
    public void failOnWrite() {
        failing = true;
    }

    /**
     * Makes writes work again.
     */
    public void reset() {
        failing = false;
    }

    @Override
    public void add(String type, String payload) {
        if (failing) {
            throw new IllegalStateException("The outbox cannot write");
        }
        delegate.add(type, payload);
    }

    @Override
    public List<OutboxEvent> list() {
        return delegate.list();
    }

    @Override
    public List<OutboxEvent> list(int limit) {
        return delegate.list(limit);
    }
}
