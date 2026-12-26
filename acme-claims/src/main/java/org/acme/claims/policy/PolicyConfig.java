package org.acme.claims.policy;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Configuration of the Policy read tables.
 */
@ConfigMapping(prefix = "acme.policy")
public interface PolicyConfig {

    /**
     * The implementation behind {@link PolicyService}: {@code fake} or {@code view}.
     */
    @WithDefault("fake")
    PolicySource source();
}
