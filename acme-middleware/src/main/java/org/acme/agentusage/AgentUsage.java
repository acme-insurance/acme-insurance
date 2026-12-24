package org.acme.agentusage;

/**
 * The agent calls of one actor in a time window, as read from the audit log.
 *
 * @param actor the actor of the {@code agent-call} entries
 * @param model the model of the calls, {@code null} when the details name none
 * @param calls the number of calls
 * @param inputTokens the input tokens of the calls that reported usage
 * @param outputTokens the output tokens of the calls that reported usage
 * @param callsWithoutUsage the number of calls that reported no token usage
 */
public record AgentUsage(String actor, String model, long calls, long inputTokens, long outputTokens, long callsWithoutUsage) {
}
