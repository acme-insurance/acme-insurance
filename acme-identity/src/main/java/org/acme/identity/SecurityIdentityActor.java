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
        if (!config.enabled() || identity.isAnonymous()) {
            return Optional.empty();
        }
        return Optional.ofNullable(identity.getPrincipal().getName());
    }

    @Override
    public String workload() {
        return runtimeConfig.getValue("quarkus.application.name", String.class);
    }

    @Override
    public <T> T runFor(String person, java.util.function.Supplier<T> task) {
        throw new UnsupportedOperationException();
    }
}
