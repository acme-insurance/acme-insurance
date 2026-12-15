package org.acme.claims;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import jakarta.validation.constraints.Min;

import java.time.Duration;

/**
 * Settings of the recovery of claims stuck in {@code REGISTERED} or {@code ASSESSING}.
 */
@ConfigMapping(prefix = "acme.claims")
public interface StuckAssessmentConfig {

    /**
     * How long a claim may stay in {@code REGISTERED} before the recovery job assesses it, or in {@code ASSESSING} before it fails it.
     */
    @WithDefault("10m")
    Duration assessmentTimeout();

    /**
     * How often the recovery job runs.
     */
    @WithDefault("1m")
    Duration recoveryInterval();

    /**
     * How many overdue {@code REGISTERED} claims one run of the recovery job assesses, oldest first. The next run
     * takes the rest.
     */
    @WithDefault("100")
    @Min(1)
    int recoveryBatchSize();
}
