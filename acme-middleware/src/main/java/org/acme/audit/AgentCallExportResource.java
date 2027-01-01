package org.acme.audit;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.ws.rs.BadRequestException;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.StringNode;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * Exports the agent calls of the audit log, read-only.
 */
@Path("/audit/agent-calls")
@RunOnVirtualThread
public class AgentCallExportResource {

    private static final int DEFAULT_LIMIT = 1000;
    private static final int MAX_LIMIT = 10000;

    private final AuditLog auditLog;
    private final ObjectMapper objectMapper;

    /**
     * Creates the resource.
     *
     * @param auditLog the audit log to read
     * @param objectMapper parses the stored details
     */
    public AgentCallExportResource(AuditLog auditLog, ObjectMapper objectMapper) {
        this.auditLog = auditLog;
        this.objectMapper = objectMapper;
    }

    /**
     * Lists the {@code agent-call} entries of one actor in a time window.
     *
     * @param actor the agent name, required, at most 200 characters
     * @param from the start of the window (ISO instant), included, required
     * @param to the end of the window (ISO instant), excluded, required, after {@code from}
     * @param limit the most entries to return, from 1 to 10000, 1000 when absent
     * @return the entries, oldest first, empty when there are none
     */
    @GET
    @RolesAllowed("operator")
    public List<AgentCallResponse> agentCalls(@QueryParam("actor") String actor, @QueryParam("from") String from,
            @QueryParam("to") String to, @QueryParam("limit") String limit) {
        if (actor == null || actor.isBlank()) {
            throw new BadRequestException("actor is required");
        }
        if (actor.length() > PersistentAuditLog.MAX_LENGTH) {
            throw new BadRequestException("actor must not be longer than " + PersistentAuditLog.MAX_LENGTH + " characters");
        }
        Instant start = parseInstant(from, "from");
        Instant end = parseInstant(to, "to");
        if (!start.isBefore(end)) {
            throw new BadRequestException("from must be before to");
        }
        return auditLog.agentCalls(actor, start, end, parseLimit(limit)).stream()
                .map(call -> new AgentCallResponse(call.id(), call.subject(), call.actor(), call.recordedAt(),
                        parseDetails(call.details())))
                .toList();
    }

    private JsonNode parseDetails(String details) {
        try {
            return objectMapper.readTree(details);
        } catch (JacksonException e) {
            return StringNode.valueOf(details);
        }
    }

    /**
     * Parses by hand: a failed conversion of a typed query parameter would give a 404.
     */
    private static int parseLimit(String value) {
        if (value == null || value.isEmpty()) {
            return DEFAULT_LIMIT;
        }
        try {
            int limit = Integer.parseInt(value);
            if (limit < 1 || limit > MAX_LIMIT) {
                throw new BadRequestException("limit must be between 1 and " + MAX_LIMIT);
            }
            return limit;
        } catch (NumberFormatException e) {
            throw new BadRequestException("limit must be a whole number", e);
        }
    }

    private static Instant parseInstant(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new BadRequestException(name + " is required");
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            throw new BadRequestException(name + " must be an ISO instant", e);
        }
    }
}
