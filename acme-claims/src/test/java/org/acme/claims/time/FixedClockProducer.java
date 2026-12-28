package org.acme.claims.time;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.enterprise.inject.Produces;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

/**
 * Test double that replaces the shared clock by a clock fixed in UTC.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class FixedClockProducer {

    @Produces
    @ApplicationScoped
    public Clock clock() {
        return Clock.fixed(Instant.parse("2026-06-30T22:30:00Z"), ZoneOffset.UTC);
    }
}
