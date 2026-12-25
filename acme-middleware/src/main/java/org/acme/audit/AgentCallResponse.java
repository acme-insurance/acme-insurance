package org.acme.audit;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;

/**
 * An {@code agent-call} entry in the export.
 *
 * @param id the id of the entry
 * @param subject the id of what the call was about
 * @param actor the agent that was called
 * @param recordedAt when the entry was recorded
 * @param details the stored details as a JSON value
 */
public record AgentCallResponse(long id, String subject, String actor, Instant recordedAt, JsonNode details) {
}
