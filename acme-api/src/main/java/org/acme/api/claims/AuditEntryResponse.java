package org.acme.api.claims;

import java.time.Instant;

/**
 * One entry of the audit trail of a claim.
 *
 * @param actor who acted: an agent, a component or an adjuster
 * @param action what was done
 * @param details the details of the entry, JSON text
 * @param recordedAt when the entry was recorded
 */
public record AuditEntryResponse(String actor, String action, String details, Instant recordedAt) {
}
