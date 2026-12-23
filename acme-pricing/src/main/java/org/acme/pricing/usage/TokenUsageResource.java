package org.acme.pricing.usage;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import org.acme.agentusage.AgentUsageReport;
import org.acme.api.usage.TokenUsageResponse;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * The token usage of the agents, read from the audit log.
 */
@Path("/usage/tokens")
@RunOnVirtualThread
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
        Instant start = parse(from, "from");
        Instant end = parse(to, "to");
        if (!start.isBefore(end)) {
            throw new BadRequestException("from must be before to");
        }
        return report.between(start, end).stream()
                .map(usage -> new TokenUsageResponse(usage.actor(), usage.calls(), usage.inputTokens(),
                        usage.outputTokens(), usage.callsWithoutUsage()))
                .toList();
    }

    /**
     * Parses an instant by hand: a failed conversion of a typed query parameter would give a 404.
     */
    private static Instant parse(String value, String name) {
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
