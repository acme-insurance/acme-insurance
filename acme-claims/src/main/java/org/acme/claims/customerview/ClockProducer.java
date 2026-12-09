package org.acme.claims.customerview;

import java.time.Clock;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;

/**
 * Provides the system clock, so that time-dependent code can be tested with a fixed clock.
 */
@ApplicationScoped
public class ClockProducer {

    /**
     * Produces the system clock in the system time zone.
     *
     * @return the clock
     */
    @Produces
    @ApplicationScoped
    public Clock clock() {
        return Clock.systemDefaultZone();
    }
}
