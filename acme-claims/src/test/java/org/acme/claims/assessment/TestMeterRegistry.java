package org.acme.claims.assessment;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

/**
 * A registry that keeps the values it records. The OpenTelemetry registry of the application only exports them, so a
 * test cannot read a value from it.
 */
class TestMeterRegistry {

    @Produces
    @Singleton
    SimpleMeterRegistry simpleRegistry() {
        return new SimpleMeterRegistry();
    }
}
