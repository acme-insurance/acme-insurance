package org.acme.outbox;

import java.time.Instant;

/**
 * An event stored in the outbox.
 *
 * @param id the id of the row that stores the event
 * @param type the event type
 * @param payload the event payload, JSON text
 * @param createdAt when the event was stored
 */
public record OutboxEvent(long id, String type, String payload, Instant createdAt) {
}
