package org.acme.outbox;

import java.time.Instant;

/**
 * An event stored in the outbox.
 *
 * @param type the event type
 * @param payload the event payload, JSON text
 * @param createdAt when the event was stored
 */
public record OutboxEvent(String type, String payload, Instant createdAt) {
}
