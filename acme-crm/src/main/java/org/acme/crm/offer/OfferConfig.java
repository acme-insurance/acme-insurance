package org.acme.crm.offer;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import jakarta.validation.constraints.Min;

import java.time.Duration;

/**
 * Configuration of the offer list.
 */
@ConfigMapping(prefix = "acme.crm.offers")
public interface OfferConfig {

    /**
     * Maximum number of offers returned by the list of offers.
     */
    @WithDefault("100")
    @Min(1)
    int pageSize();

    /**
     * How often the job that writes the deferred offers runs.
     */
    @WithDefault("1m")
    Duration deferredRetry();
}
