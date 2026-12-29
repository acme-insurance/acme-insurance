package org.acme.claims;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.validation.ClockProvider;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.function.Supplier;

/**
 * Gives the request validation, such as {@code @PastOrPresent}, the shared clock in the business time zone.
 * The zone is read at each use, not at creation, because the validator is created while the configuration is
 * still being validated.
 */
@ApplicationScoped
public class BusinessClockProvider implements ClockProvider {

    private final Clock clock;

    @Inject
    public BusinessClockProvider(Clock clock, Instance<BusinessTimeConfig> config) {
        this.clock = new BusinessClock(clock, () -> config.get().zone());
    }

    private BusinessClockProvider(Clock clock, Supplier<ZoneId> zone) {
        this.clock = new BusinessClock(clock, zone);
    }

    /**
     * Creates a provider for a zone known by a supplier, for tests without CDI.
     *
     * @param clock the shared clock
     * @param zone the business time zone, read at each use
     * @return the provider
     */
    public static BusinessClockProvider of(Clock clock, Supplier<ZoneId> zone) {
        return new BusinessClockProvider(clock, zone);
    }

    @Override
    public Clock getClock() {
        return clock;
    }

    /**
     * Clock that tells the instant of the shared clock in the business zone.
     */
    private static final class BusinessClock extends Clock {

        private final Clock delegate;

        private final Supplier<ZoneId> zone;

        private BusinessClock(Clock delegate, Supplier<ZoneId> zone) {
            this.delegate = delegate;
            this.zone = zone;
        }

        @Override
        public ZoneId getZone() {
            return zone.get();
        }

        @Override
        public Clock withZone(ZoneId other) {
            return delegate.withZone(other);
        }

        @Override
        public Instant instant() {
            return delegate.instant();
        }
    }
}
