package org.acme.claims.payments;

import cloud.openworkflow.sdk.impl.WorkflowInstance;
import io.quarkus.signals.Signal;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The payment workflow of a claim that the bank rejects waits for a corrected IBAN, without holding the Kafka message.
 */
@QuarkusTest
@TestProfile(InvalidIbanProfile.class)
class ClaimPaymentWaitTest {

    @Inject
    ClaimPaymentWorkflow workflow;

    @Inject
    PaymentService payments;

    @Inject
    Signal<IbanCorrected> ibanCorrected;

    private UUID rejectedClaim() {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(ClaimPaymentWorkflowTest.statusOf(claimId))
                .isEqualTo(ClaimStatus.PAYMENT_REJECTED));
        return claimId;
    }

    @Test
    void ac1ARejectedPaymentLeavesTheInstanceWaitingForACorrection() {
        UUID claimId = rejectedClaim();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(
                () -> assertThat(workflow.waitingInstance(claimId)).isPresent());
        await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(workflow.waitingInstance(claimId)).isPresent();
            assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.PAYMENT_REJECTED);
        });
    }

    @Test
    void ac2TheMessageIsAcknowledgedWhileTheInstanceWaits() {
        UUID claimId = rejectedClaim();
        await().atMost(Duration.ofSeconds(10)).untilAsserted(
                () -> assertThat(workflow.waitingInstance(claimId)).isPresent());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(
                () -> assertThat(ClaimApprovedOffsets.unacknowledgedMessages()).isZero());
        assertThat(workflow.waitingInstance(claimId)).isPresent();
    }

    @Test
    void ac4ACorrectionEndsTheWaitingInstanceAndKeepsTheClaimRejected() {
        UUID claimId = rejectedClaim();
        await().atMost(Duration.ofSeconds(10)).untilAsserted(
                () -> assertThat(workflow.waitingInstance(claimId)).isPresent());
        UUID other = rejectedClaim();
        await().atMost(Duration.ofSeconds(10)).untilAsserted(
                () -> assertThat(workflow.waitingInstance(other)).isPresent());

        ibanCorrected.publish(new IbanCorrected(claimId, "DE89370400440532013000"));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(
                () -> assertThat(workflow.waitingInstance(claimId)).isEmpty());
        assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.PAYMENT_REJECTED);
        assertThat(workflow.waitingInstance(other)).isPresent();
    }

    @Test
    void ac1ARestoredInstanceLeavesTheWaitOnTheCorrectionOfItsClaim() {
        // An instance started from the definition has no in-memory run, as one restored after a restart.
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        WorkflowInstance instance = workflow.instance(new ClaimPaymentRequest(UUID.randomUUID().toString(), claimId,
                "CAR-2024-0042", new BigDecimal("4800.00"), "EUR"));
        instance.start();
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(ClaimPaymentWorkflowTest.statusOf(claimId))
                .isEqualTo(ClaimStatus.PAYMENT_REJECTED));
        assertThat(workflow.waitingInstance(claimId)).as("no in-memory run, as after a restart").isEmpty();

        // The listener registers without a signal: publish until the instance leaves the wait.
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            ibanCorrected.publish(new IbanCorrected(claimId, "DE89370400440532013000"));
            assertThat(instance.completedAt()).isNotNull();
        });
        assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.PAYMENT_REJECTED);
    }

    @Test
    void ac5ADuplicateMessageStartsNoSecondInstanceAndNoSecondPayment() {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        String outboxId = UUID.randomUUID().toString();
        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), outboxId);
        await().atMost(Duration.ofSeconds(30)).untilAsserted(
                () -> assertThat(workflow.waitingInstance(claimId)).isPresent());
        WorkflowInstance first = workflow.waitingInstance(claimId).orElseThrow();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), outboxId);
        await().atMost(Duration.ofSeconds(30)).untilAsserted(
                () -> assertThat(ClaimApprovedOffsets.unacknowledgedMessages()).isZero());

        assertThat(workflow.waitingInstance(claimId)).containsSame(first);
        assertThat(payments.paymentsOf(claimId)).hasSize(1);
    }
}
