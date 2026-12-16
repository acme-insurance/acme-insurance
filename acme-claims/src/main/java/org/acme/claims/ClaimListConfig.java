package org.acme.claims;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import jakarta.validation.constraints.Min;

/**
 * Settings of the claim list.
 */
@ConfigMapping(prefix = "acme.claims")
public interface ClaimListConfig {

    /**
     * Number of claims on one page of {@code GET /claims}.
     */
    @WithDefault("20")
    @Min(1)
    int listPageSize();
}
