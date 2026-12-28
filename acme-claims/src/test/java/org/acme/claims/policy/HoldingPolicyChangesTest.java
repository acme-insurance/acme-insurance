package org.acme.claims.policy;

import org.junit.jupiter.api.Test;

import org.acme.api.policy.PolicyRecord;

import java.time.Duration;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HoldingPolicyChangesTest {

    @Test
    void awaitHeldFailsNamingTheMissingEventWhenItNeverArrives() {
        HoldingPolicyChanges changes = new HoldingPolicyChanges();
        changes.holdEventWithKey("policy-42");

        assertThatThrownBy(() -> changes.awaitHeld(Duration.ofMillis(100)))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("policy-42");
    }

    @Test
    void awaitHeldReturnsWhenTheHeldEventArrives() throws Exception {
        HoldingPolicyChanges changes = new HoldingPolicyChanges();
        changes.holdEventWithKey("policy-42");
        Thread caller = Thread.ofPlatform().daemon().start(() -> changes.applyPolicy("policy-42",
                new PolicyRecord("policy-42", "", "", "", LocalDate.EPOCH, LocalDate.EPOCH, 0, 0, 1, 1, false)));
        try {
            changes.awaitHeld();

            assertThat(changes.isHolding()).isTrue();
        } finally {
            caller.interrupt();
            caller.join();
        }
    }
}
