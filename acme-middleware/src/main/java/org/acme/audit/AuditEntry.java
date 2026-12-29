package org.acme.audit;

import java.time.Instant;

/**
 * An entry of the audit log.
 *
 * @param id the id of the entry, unique and growing in recording order
 * @param subject the id of what the entry is about
 * @param actor who acted
 * @param action what was done
 * @param details the details, JSON text
 * @param recordedAt when the entry was recorded
 */
public record AuditEntry(long id, String subject, String actor, String action, String details, Instant recordedAt) {
}
