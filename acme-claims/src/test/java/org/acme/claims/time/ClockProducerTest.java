package org.acme.claims.time;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;

import jakarta.inject.Inject;

import io.quarkus.arc.Arc;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

/**
 * Checks that the application-wide clock comes from the producer in acme-middleware.
 */
@QuarkusTest
class ClockProducerTest {

    @Inject
    Clock injected;

    /**
     * AC1: the Clock bean is the system clock from the single producer in acme-middleware.
     */
    @Test
    void clockComesFromMiddlewareProducer() {
        var handle = Arc.container().instance(Clock.class);

        assertThat(handle.isAvailable()).isTrue();
        assertThat(handle.getBean().getBeanClass().getName()).isEqualTo("org.acme.time.ClockProducer");
        assertThat(injected.getZone()).isEqualTo(Clock.systemDefaultZone().getZone());
    }

    /**
     * AC3: the application no longer has its own ClockProducer.
     */
    @Test
    void applicationHasNoOwnClockProducer() {
        assertThatThrownBy(() -> Class.forName("org.acme.claims.time.ClockProducer"))
                .isInstanceOf(ClassNotFoundException.class);
    }
}
