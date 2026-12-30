package org.acme.claims.payments;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.ClaimCleanup;
import org.acme.claims.ClaimEntity;
import org.acme.claims.KafkaTopic;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.awaitility.Awaitility.await;

/**
 * Deleting the claims while the payment workflow is still running does not fail, and the recorder leaves the
 * deleted claim alone.
 */
@QuarkusTest
@TestProfile(SwitchablePaymentProfile.class)
class ClaimCleanupRaceTest {

    private static final String DEAD_LETTER_TOPIC = "claim-approved-payments-dlq";

    @Inject
    PaymentService payments;

    @BeforeEach
    void switchPayments() {
        SwitchablePaymentService.mode = SwitchablePaymentService.Mode.HOLD;
        SwitchablePaymentService.recordPayment = true;
    }

    @Test
    void ac1CleanupDuringTheHeldPaymentDoesNotThrowAndTheRecorderLeavesTheClaimAlone() throws InterruptedException {
        UUID claimId = QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.parse("2026-11-21T10:00:00Z");
            claim.incidentDate = LocalDate.parse("2026-11-20");
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof";
            claim.status = ClaimStatus.APPROVED;
            claim.persist();
            return claim.id;
        });
        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());
        assertThat(SwitchablePaymentService.entered.await(30, TimeUnit.SECONDS)).isTrue();

        assertThatCode(ClaimCleanup::deleteAll).doesNotThrowAnyException();
        SwitchablePaymentService.release.countDown();

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(payments.paymentsOf(claimId)).hasSize(1));
        // The record is acknowledged once the recorder is done with it, dead letter included.
        ClaimApprovedOffsets.awaitAllAcknowledged();
        assertThat(QuarkusTransaction.requiringNew().call(() -> ClaimEntity.count())).isZero();
        assertThat(KafkaTopic.recordsWithKey(DEAD_LETTER_TOPIC, claimId.toString())).isEmpty();
    }
}
