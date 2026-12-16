package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The settle timeout has a documented default.
 */
@QuarkusTest
class PaymentWorkflowConfigTest {

    @Inject
    PaymentWorkflowConfig config;

    @Test
    void ac2WithoutAConfiguredValueTheSettleTimeoutIsFiveMinutes() {
        assertThat(config.settleTimeout()).isEqualTo(Duration.ofMinutes(5));
    }
}
