package org.acme.audit;

import java.time.Instant;

/**
 * An {@code agent-call} entry of the audit log, as exported.
 *
 * @param id the id of the entry
 * @param subject the id of what the call was about
 * @param actor the agent that was called
 * @param recordedAt when the entry was recorded
 * @param details the details, JSON text as stored
 */
public record AgentCall(long id, String subject, String actor, Instant recordedAt, String details) {
}
