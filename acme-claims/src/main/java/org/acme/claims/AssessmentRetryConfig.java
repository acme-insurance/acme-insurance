package org.acme.claims;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import jakarta.validation.constraints.Min;

import java.time.Duration;

/**
 * Settings of the retry of an assessment that failed for a transient model error.
 */
@ConfigMapping(prefix = "acme.claims")
public interface AssessmentRetryConfig {

    /**
     * How many times a claim is assessed at most, the first assessment included. When they are used up, the claim
     * ends in {@code ASSESSMENT_FAILED}.
     */
    @WithDefault("3")
    @Min(1)
    int maxAssessmentAttempts();

    /**
     * How long to wait after the first failed assessment. The delay is doubled after each further attempt.
     */
    @WithDefault("30s")
    Duration assessmentRetryDelay();
}
