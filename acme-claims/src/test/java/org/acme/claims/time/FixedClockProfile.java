package org.acme.claims.time;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Set;

/**
 * Fixes the shared clock at 2026-06-30T22:30:00Z, which is 00:30 on 2026-07-01 in Paris.
 */
public class FixedClockProfile implements QuarkusTestProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        return Set.of(FixedClockProducer.class);
    }
}
