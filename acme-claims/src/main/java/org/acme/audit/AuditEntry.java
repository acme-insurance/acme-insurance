package org.acme.audit;

import java.time.Instant;

/**
 * An entry of the audit log.
 *
 * @param subject the id of what the entry is about
 * @param actor who acted
 * @param action what was done
 * @param details the details, JSON text
 * @param recordedAt when the entry was recorded
 */
public record AuditEntry(String subject, String actor, String action, String details, Instant recordedAt) {
}
