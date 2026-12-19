package org.acme.claims;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import jakarta.validation.constraints.Min;

/**
 * Limit of the assessments that run at the same time in one instance of Claims.
 */
@ConfigMapping(prefix = "acme.claims")
public interface AssessmentLimitConfig {

    /**
     * How many assessments run at the same time. A claim above the limit stays {@code REGISTERED} until a slot is free.
     */
    @WithDefault("10")
    @Min(1)
    int maxParallelAssessments();
}
