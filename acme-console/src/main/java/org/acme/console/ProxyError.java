package org.acme.console;

/**
 * Body of the 502 answer when a target application cannot be reached in time.
 *
 * @param application name of the application, as in the URL: claims, pricing or crm
 * @param error what went wrong, in one sentence
 */
public record ProxyError(String application, String error) {
}
