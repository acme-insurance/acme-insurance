package org.acme.claims.routing;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

import java.math.BigDecimal;

/**
 * Thresholds of the routing of proposals.
 */
@ConfigMapping(prefix = "acme.claims.routing")
public interface RoutingConfig {

    /**
     * A claim whose payable amount is above this amount, in euros, goes to an adjuster.
     */
    @WithDefault("2000.00")
    BigDecimal amountThreshold();

    /**
     * When false, every claim goes to an adjuster. Read at startup.
     */
    @WithDefault("true")
    boolean automaticApproval();
}
