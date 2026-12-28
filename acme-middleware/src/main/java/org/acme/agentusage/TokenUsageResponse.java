package org.acme.agentusage;

import java.math.BigDecimal;

/**
 * The token usage of one agent in a time window.
 *
 * @param agent the agent name
 * @param model the model of the calls, {@code null} when the details name none
 * @param calls the number of calls
 * @param inputTokens the input tokens of the calls that reported usage
 * @param outputTokens the output tokens of the calls that reported usage
 * @param callsWithoutUsage the number of calls that reported no token usage
 * @param costEur the cost in EUR rounded to 6 decimals, {@code null} when the model has no price
 */
public record TokenUsageResponse(String agent, String model, long calls, long inputTokens,
        long outputTokens, long callsWithoutUsage, BigDecimal costEur) {
}
