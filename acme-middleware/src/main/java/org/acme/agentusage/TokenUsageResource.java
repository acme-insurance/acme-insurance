package org.acme.agentusage;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;

import java.util.List;

/**
 * The token usage of the agents, read from the audit log.
 */
@Path("/usage/tokens")
public class TokenUsageResource {

    private final AgentUsageReport report;

    public TokenUsageResource(AgentUsageReport report) {
        this.report = report;
    }

    /**
     * Totals the agent calls of a time window.
     *
     * @param from the start of the window (ISO instant), included, required
     * @param to the end of the window (ISO instant), excluded, required, after {@code from}
     * @return one row per agent sorted by name, empty when no call is in the window
     */
    @GET
    public List<TokenUsageResponse> tokens(@QueryParam("from") String from, @QueryParam("to") String to) {
        throw new UnsupportedOperationException();
    }
}
