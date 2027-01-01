package org.acme.console;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class TrackedClientTest {

    private final AtomicInteger closed = new AtomicInteger();
    private final TrackedClient<String> tracked = new TrackedClient<>("client", closed::incrementAndGet);

    @Test
    void staysOpenWhileACallIsRunningAfterItIsRetired() {
        assertThat(tracked.acquire()).isTrue();

        tracked.retire();

        assertThat(closed).hasValue(0);
    }

    @Test
    void closesOnceWhenTheLastCallEnds() {
        tracked.acquire();
        tracked.acquire();
        tracked.retire();

        tracked.release();
        assertThat(closed).hasValue(0);

        tracked.release();
        assertThat(closed).hasValue(1);
    }

    @Test
    void closesAtOnceWhenRetiredWithoutCalls() {
        tracked.retire();

        assertThat(closed).hasValue(1);
    }

    @Test
    void closesOnlyOnceWhenRetiredTwice() {
        tracked.retire();
        tracked.retire();

        assertThat(closed).hasValue(1);
    }

    @Test
    void refusesNewCallsOnceRetired() {
        tracked.acquire();
        tracked.retire();

        assertThat(tracked.acquire()).isFalse();
    }
}
