package org.acme.claims.policy;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HoldingPolicyChangesTest {

    @Test
    void awaitHeldFailsNamingTheMissingEventWhenItNeverArrives() {
        HoldingPolicyChanges changes = new HoldingPolicyChanges(new ObjectMapper());
        changes.holdEventWithKey("policy-42");

        assertThatThrownBy(() -> changes.awaitHeld(Duration.ofMillis(100)))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("policy-42");
    }

    @Test
    void awaitHeldReturnsWhenTheHeldEventArrives() throws Exception {
        HoldingPolicyChanges changes = new HoldingPolicyChanges(new ObjectMapper());
        changes.holdEventWithKey("policy-42");
        Thread caller = Thread.ofPlatform().daemon().start(() -> changes.applyPolicy("policy-42", "{}"));
        try {
            changes.awaitHeld();

            assertThat(changes.isHolding()).isTrue();
        } finally {
            caller.interrupt();
            caller.join();
        }
    }
}
