package org.acme.claims.time;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;

import jakarta.inject.Inject;

import io.quarkus.arc.Arc;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

/**
 * Checks that the application-wide clock comes from the time package.
 */
@QuarkusTest
class ClockProducerTest {

    @Inject
    Clock injected;

    /**
     * AC1: the Clock bean is produced outside the customerview package, from the system clock.
     */
    @Test
    void clockIsProducedOutsideCustomerView() {
        var handle = Arc.container().instance(Clock.class);

        assertThat(handle.isAvailable()).isTrue();
        assertThat(handle.getBean().getBeanClass().getName()).isEqualTo("org.acme.claims.time.ClockProducer");
        assertThat(injected.getZone()).isEqualTo(Clock.systemDefaultZone().getZone());
    }
}
