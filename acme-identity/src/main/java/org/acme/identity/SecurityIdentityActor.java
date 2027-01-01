package org.acme.identity;

import java.util.Optional;

import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ContextNotActiveException;
import org.eclipse.microprofile.config.Config;

/**
 * {@link CurrentActor} backed by the security identity of the request.
 */
@ApplicationScoped
public class SecurityIdentityActor implements CurrentActor {

    /**
     * The person a task runs for, bound by {@link #runFor}. Structured concurrency forks inherit it.
     */
    private static final ScopedValue<String> TASK_PERSON = ScopedValue.newInstance();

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
        if (!config.enabled()) {
            return Optional.empty();
        }
        if (TASK_PERSON.isBound()) {
            return Optional.of(TASK_PERSON.get());
        }
        try {
            if (identity.isAnonymous()) {
                return Optional.empty();
            }
            return Optional.ofNullable(identity.getPrincipal().getName());
        } catch (ContextNotActiveException e) {
            // No request runs, for example a message consumed without a person in its headers.
            return Optional.empty();
        }
    }

    @Override
    public String workload() {
        return runtimeConfig.getValue("quarkus.application.name", String.class);
    }

    @Override
    public <T> T runFor(String person, java.util.function.Supplier<T> task) {
        if (person == null) {
            return task.get();
        }
        return ScopedValue.where(TASK_PERSON, person).call(task::get);
    }
}
