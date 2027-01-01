package org.acme.console;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Settings the console serves to the page.
 *
 * @param pollIntervalMs how often the page polls a claim being assessed, in milliseconds
 * @param adjusterPollIntervalMs how often the page polls a claim that waits for an adjuster, in milliseconds
 * @param traceUrl URL of a trace with its {@code {traceId}} placeholder, absent when the setting is not set
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PageConfig(long pollIntervalMs, long adjusterPollIntervalMs, String traceUrl) {
}
