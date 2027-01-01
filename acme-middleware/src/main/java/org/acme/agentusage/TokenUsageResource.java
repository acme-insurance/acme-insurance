package org.acme.agentusage;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.ws.rs.BadRequestException;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;

import org.acme.llm.LlmConfig;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * The token usage of the agents, read from the audit log.
 */
@Path("/usage/tokens")
@RunOnVirtualThread
public class TokenUsageResource {

    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

    private final AgentUsageReport report;
    private final LlmConfig config;

    /**
     * Creates the resource.
     *
     * @param report the usage totals
     * @param config the LLM configuration, for the prices per model
     */
    public TokenUsageResource(AgentUsageReport report, LlmConfig config) {
        this.report = report;
        this.config = config;
    }

    /**
     * Totals the agent calls of a time window.
     *
     * @param from the start of the window (ISO instant), included, required
     * @param to the end of the window (ISO instant), excluded, required, after {@code from}
     * @return one row per agent and model sorted by name, empty when no call is in the window
     */
    @GET
    @RolesAllowed("operator")
    public List<TokenUsageResponse> tokens(@QueryParam("from") String from, @QueryParam("to") String to) {
        Instant start = parse(from, "from");
        Instant end = parse(to, "to");
        if (!start.isBefore(end)) {
            throw new BadRequestException("from must be before to");
        }
        return report.between(start, end).stream()
                .map(usage -> new TokenUsageResponse(usage.actor(), usage.model(), usage.calls(), usage.inputTokens(),
                        usage.outputTokens(), usage.callsWithoutUsage(), cost(usage)))
                .toList();
    }

    /**
     * The cost of a row in EUR rounded to 6 decimals, or null when its model has no price.
     */
    private BigDecimal cost(AgentUsage usage) {
        LlmConfig.ModelPrice price = usage.model() == null ? null : config.prices().get(usage.model());
        if (price == null) {
            return null;
        }
        return price.inputPerMillion().multiply(BigDecimal.valueOf(usage.inputTokens()))
                .add(price.outputPerMillion().multiply(BigDecimal.valueOf(usage.outputTokens())))
                .divide(MILLION, 6, RoundingMode.HALF_UP);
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
