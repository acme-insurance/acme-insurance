package org.acme.audit;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;

import java.time.Instant;
import java.util.List;

/**
 * Exports the agent calls of the audit log, read-only.
 */
@Path("/audit/agent-calls")
@RunOnVirtualThread
public class AgentCallExportResource {

    private final AuditLog auditLog;

    /**
     * Creates the resource.
     *
     * @param auditLog the audit log to read
     */
    public AgentCallExportResource(AuditLog auditLog) {
        this.auditLog = auditLog;
    }

    /**
     * Lists the {@code agent-call} entries of one actor in a time window.
     *
     * @param actor the agent name, required
     * @param from the start of the window (ISO instant), included, required
     * @param to the end of the window (ISO instant), excluded, required, after {@code from}
     * @param limit the most entries to return, from 1 to 10000, 1000 when absent
     * @return the entries, oldest first, empty when there are none
     */
    @GET
    public List<AgentCallResponse> agentCalls(@QueryParam("actor") String actor, @QueryParam("from") String from,
            @QueryParam("to") String to, @QueryParam("limit") String limit) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
