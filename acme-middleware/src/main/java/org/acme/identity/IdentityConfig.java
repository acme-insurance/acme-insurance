package org.acme.identity;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Security settings shared by every application.
 */
@ConfigMapping(prefix = "acme.security")
public interface IdentityConfig {

    /**
     * Whether {@code @RolesAllowed} is enforced and the person is reported. Read at run time.
     *
     * @return true when security is on
     */
    @WithDefault("false")
    boolean enabled();
}
