package org.acme.console;

/**
 * Settings the console serves to the page.
 *
 * @param pollIntervalMs how often the page polls a claim being assessed, in milliseconds
 * @param adjusterPollIntervalMs how often the page polls a claim that waits for an adjuster, in milliseconds
 */
public record PageConfig(long pollIntervalMs, long adjusterPollIntervalMs) {
}
