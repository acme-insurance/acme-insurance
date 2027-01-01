package org.acme.identity;

import io.quarkus.security.spi.runtime.AuthorizationController;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

/**
 * Turns {@code @RolesAllowed} on and off with {@code acme.security.enabled}, at run time. The priority is above the
 * one of the controller of {@code quarkus-test-security}, so the setting also decides in tests.
 */
@Alternative
@Priority(5000)
@ApplicationScoped
public class SecuritySwitch extends AuthorizationController {

    private final IdentityConfig config;

    SecuritySwitch(IdentityConfig config) {
        this.config = config;
    }

    @Override
    public boolean isAuthorizationEnabled() {
        return config.enabled();
    }
}
