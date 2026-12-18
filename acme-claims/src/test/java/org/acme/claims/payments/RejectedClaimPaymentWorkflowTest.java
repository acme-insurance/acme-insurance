package org.acme.claims.payments;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimOutcome;
import org.acme.api.claims.ClaimStatus;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.claims.ClaimEntity;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The payment workflow compensates a payment that the bank rejects: the claim waits for its payment again.
 */
@QuarkusTest
@TestProfile(InvalidIbanProfile.class)
class RejectedClaimPaymentWorkflowTest {

    @Inject
    AuditLog auditLog;

    @Test
    void ac2ABankThatRejectsTheIbanMakesThePaymentRejectedAndKeepsTheDecision() {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(ClaimPaymentWorkflowTest.statusOf(claimId))
                .isEqualTo(ClaimStatus.PAYMENT_REJECTED));
        QuarkusTransaction.requiringNew().run(() -> {
            ClaimEntity claim = ClaimEntity.findById(claimId);
            assertThat(claim.decisionOutcome).isEqualTo(ClaimOutcome.APPROVED);
            assertThat(claim.decisionAmount).isEqualByComparingTo(new BigDecimal("4800.00"));
        });
    }

    @Test
    void ac3ARejectedPaymentHasOneStatusChangeWithTheReasonInTheAuditLog() {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        String outboxId = UUID.randomUUID().toString();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), outboxId);
        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), outboxId);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(ClaimPaymentWorkflowTest.statusOf(claimId))
                .isEqualTo(ClaimStatus.PAYMENT_REJECTED));
        ClaimApprovedOffsets.awaitAllAcknowledged();
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            List<AuditEntry> changes = ClaimPaymentWorkflowTest.statusChanges(auditLog, claimId);
            assertThat(changes).hasSize(1);
            assertThat(changes.getFirst().details()).contains("PAYMENT_REJECTED").contains("INVALID_IBAN");
        });
    }
}
