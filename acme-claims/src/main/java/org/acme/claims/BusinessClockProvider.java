package org.acme.claims;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.validation.ClockProvider;

import java.time.Clock;

/**
 * Gives the request validation, such as {@code @PastOrPresent}, the shared clock in the business time zone.
 */
@ApplicationScoped
public class BusinessClockProvider implements ClockProvider {

    private final Clock clock;

    private final BusinessTimeConfig config;

    public BusinessClockProvider(Clock clock, BusinessTimeConfig config) {
        this.clock = clock;
        this.config = config;
    }

    @Override
    public Clock getClock() {
        throw new UnsupportedOperationException();
    }
}
