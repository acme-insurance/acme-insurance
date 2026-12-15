package org.acme.claims.payments;

import org.acme.api.claims.PaymentStatus;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * With the default configuration the fake bank accepts every payment.
 */
@QuarkusTest
class PaymentStatusTest {

    @Inject
    PaymentService payments;

    @Test
    void ac1ThePaymentOfMariesClaimIsPaidByDefault() {
        UUID claimId = UUID.randomUUID();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(payments.paymentsOf(claimId)).hasSize(1);
            Payment payment = payments.paymentsOf(claimId).getFirst();
            assertThat(payment.status()).isEqualTo(PaymentStatus.PAID);
            assertThat(payment.rejectionReason()).isNull();
            assertThat(payment.attempts()).isEqualTo(1);
        });
    }
}
