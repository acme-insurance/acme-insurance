package org.acme.claims;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Set;

/**
 * Replaces the outbox by a test double that can fail on write.
 */
public class OutboxProfile implements QuarkusTestProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        return Set.of(FailingOutbox.class);
    }
}
