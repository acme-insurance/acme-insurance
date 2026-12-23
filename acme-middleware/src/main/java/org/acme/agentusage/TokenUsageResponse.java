package org.acme.agentusage;

/**
 * The token usage of one agent in a time window.
 *
 * @param agent the agent name
 * @param calls the number of calls
 * @param inputTokens the input tokens of the calls that reported usage
 * @param outputTokens the output tokens of the calls that reported usage
 * @param callsWithoutUsage the number of calls that reported no token usage
 */
public record TokenUsageResponse(String agent, long calls, long inputTokens, long outputTokens,
        long callsWithoutUsage) {
}
