package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The time that {@code run} waits for the listener comes from the configuration.
 */
@QuarkusTest
@TestProfile(ListenerTimeoutProfile.class)
class ClaimPaymentListenerTimeoutTest {

    @Inject
    ClaimPaymentWorkflow workflow;

    @Inject
    ListenerRegistrationDelay registrationDelay;

    @AfterEach
    void noDelay() {
        registrationDelay.delayBy(Duration.ZERO);
    }

    @Test
    void ac1AListenerThatNeverRegistersMakesRunThrowAfterTheConfiguredTimeout() {
        registrationDelay.delayBy(Duration.ofSeconds(6));
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        ClaimPaymentRequest request = new ClaimPaymentRequest(UUID.randomUUID().toString(), claimId, "CAR-2024-0042",
                new BigDecimal("4800.00"), "EUR");

        long start = System.nanoTime();
        assertThatThrownBy(() -> workflow.run(request)).isInstanceOf(IllegalStateException.class);
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        assertThat(elapsed).isLessThan(Duration.ofSeconds(5));
    }
}
