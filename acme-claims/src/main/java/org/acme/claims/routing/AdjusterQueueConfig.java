package org.acme.claims.routing;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Settings of the adjuster queue.
 */
@ConfigMapping(prefix = "acme.claims")
public interface AdjusterQueueConfig {

    /**
     * Number of claims on one page of the adjuster queue.
     */
    @WithDefault("20")
    int adjusterPageSize();
}
