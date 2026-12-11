package org.acme.audit;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Audit log stored in PostgreSQL through {@link AuditEntryEntity}.
 */
@ApplicationScoped
public class PersistentAuditLog implements AuditLog {

    @Override
    @Transactional
    public void record(String subject, String actor, String action, String details) {
        requireText(subject, "subject");
        requireText(actor, "actor");
        requireText(action, "action");
        if (details == null) {
            throw new IllegalArgumentException("details must not be null");
        }
        AuditEntryEntity row = new AuditEntryEntity();
        row.subject = subject;
        row.actor = actor;
        row.action = action;
        row.details = details;
        row.recordedAt = Instant.now();
        row.persist();
    }

    @Override
    @Transactional
    public List<AuditEntry> entriesOf(String subject) {
        return AuditEntryEntity.listBySubject(subject).stream()
                .map(row -> new AuditEntry(row.subject, row.actor, row.action, row.details, row.recordedAt))
                .toList();
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
    }
}
