package org.acme.api.claims;

/**
 * Why the automatic assessment of a claim failed.
 *
 * @param step the step that failed
 * @param reason why it failed
 */
public record AssessmentFailure(String step, String reason) {
}
