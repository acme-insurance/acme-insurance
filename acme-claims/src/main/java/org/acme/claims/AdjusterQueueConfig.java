package org.acme.claims;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import jakarta.validation.constraints.Min;

/**
 * Settings of the adjuster queue.
 */
@ConfigMapping(prefix = "acme.claims")
public interface AdjusterQueueConfig {

    /**
     * Number of claims on one page of the adjuster queue.
     */
    @WithDefault("20")
    @Min(1)
    int adjusterPageSize();
}
