package org.acme.audit;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.util.List;

/**
 * Test double for the audit log: it stores entries like the real one, or fails on write when told to.
 */
@Alternative
@ApplicationScoped
public class FailingAuditLog implements AuditLog {

    private final PersistentAuditLog delegate;
    private volatile boolean failing;

    public FailingAuditLog(PersistentAuditLog delegate) {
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
    public void record(String subject, String actor, String action, String details) {
        if (failing) {
            throw new IllegalStateException("The audit log cannot write");
        }
        delegate.record(subject, actor, action, details);
    }

    @Override
    public List<AuditEntry> entriesOf(String subject) {
        return delegate.entriesOf(subject);
    }
}
