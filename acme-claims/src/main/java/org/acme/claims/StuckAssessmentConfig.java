package org.acme.claims;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

import java.time.Duration;

/**
 * Settings of the recovery of claims stuck in {@code ASSESSING}.
 */
@ConfigMapping(prefix = "acme.claims")
public interface StuckAssessmentConfig {

    /**
     * How long a claim may stay in {@code ASSESSING} before the recovery job fails it.
     */
    @WithDefault("10m")
    Duration assessmentTimeout();

    /**
     * How often the recovery job runs.
     */
    @WithDefault("1m")
    Duration recoveryInterval();
}
