package org.acme.pricing;

import java.time.Duration;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Settings of the exposure view.
 */
@ConfigMapping(prefix = "acme.pricing")
public interface ExposureConfig {

    /**
     * How far back a loss counts in the exposure of a region.
     */
    @WithDefault("90d")
    Duration exposurePeriod();
}
