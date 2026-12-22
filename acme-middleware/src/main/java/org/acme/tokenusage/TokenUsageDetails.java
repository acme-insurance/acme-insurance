package org.acme.tokenusage;

/**
 * The tokens the chat model reported for one agent call, as recorded in the details of an audit entry.
 *
 * @param inputTokens the input tokens, or {@code null} when the model did not report them
 * @param outputTokens the output tokens, or {@code null} when the model did not report them
 */
public record TokenUsageDetails(Integer inputTokens, Integer outputTokens) {
}
