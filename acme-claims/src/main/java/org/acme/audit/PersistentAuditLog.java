package org.acme.audit;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;

/**
 * Audit log stored in PostgreSQL through {@link AuditEntryEntity}.
 */
@ApplicationScoped
public class PersistentAuditLog implements AuditLog {

    @Override
    public void record(String subject, String actor, String action, String details) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<AuditEntry> entriesOf(String subject) {
        throw new UnsupportedOperationException();
    }
}
