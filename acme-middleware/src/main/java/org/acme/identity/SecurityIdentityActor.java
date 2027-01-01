package org.acme.identity;

import java.util.Optional;

import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.Config;

/**
 * {@link CurrentActor} backed by the security identity of the request.
 */
@ApplicationScoped
public class SecurityIdentityActor implements CurrentActor {

    private final SecurityIdentity identity;
    private final IdentityConfig config;
    private final Config runtimeConfig;

    SecurityIdentityActor(SecurityIdentity identity, IdentityConfig config, Config runtimeConfig) {
        this.identity = identity;
        this.config = config;
        this.runtimeConfig = runtimeConfig;
    }

    @Override
    public Optional<String> person() {
        throw new UnsupportedOperationException();
    }

    @Override
    public String workload() {
        throw new UnsupportedOperationException();
    }
}
