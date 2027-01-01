package org.acme.api.claims;

import java.time.Instant;

/**
 * One entry of the audit trail of a claim.
 *
 * @param actor who acted: an agent, a component or an adjuster
 * @param action what was done
 * @param details the details of the entry, JSON text
 * @param recordedAt when the entry was recorded
 * @param onBehalfOf the person the entry was made for, null when there is no person
 * @param workload the application that recorded the entry, null for old entries
 * @param changed true when the entry no longer matches its hash or the hash before it (ADR 0017)
 */
public record AuditEntryResponse(String actor, String action, String details, Instant recordedAt,
        String onBehalfOf, String workload, boolean changed) {
}
