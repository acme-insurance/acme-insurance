package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The switchable double goes back to the normal fake after each test.
 */
@QuarkusTest
@TestProfile(SwitchablePaymentProfile.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class SwitchablePaymentServiceTest {

    @Inject
    PaymentService payments;

    @Test
    @Order(1)
    void aTestSetsTheDoubleToFail() {
        SwitchablePaymentService.mode = SwitchablePaymentService.Mode.FAIL_WITH_LOOKUP;

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> payments.paymentsOf(UUID.randomUUID()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @Order(2)
    void ac1TheNextTestFindsTheNormalFakePaymentService() {
        UUID claimId = UUID.randomUUID();

        boolean recorded = payments.pay(UUID.randomUUID().toString(), claimId, "CAR-2024-0042",
                new BigDecimal("4800.00"), "EUR");

        assertThat(recorded).isTrue();
        assertThat(payments.paymentsOf(claimId)).hasSize(1);
    }
}
