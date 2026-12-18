package org.acme.claims.payments;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimOutcome;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.claims.ClaimEntity;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The payment workflow records the bank's accepting answer on the claim.
 */
@QuarkusTest
class ClaimPaymentWorkflowTest {

    static final String STATUS_CHANGE = "status-change";

    @Inject
    AuditLog auditLog;

    @Inject
    ClaimPaymentWorkflow workflow;

    /**
     * Stores Marie's approved claim: 4800.00 EUR on her car policy.
     */
    static UUID approvedClaim() {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.parse("2026-11-21T10:00:00Z");
            claim.incidentDate = LocalDate.parse("2026-11-20");
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the car";
            claim.status = ClaimStatus.APPROVED;
            claim.decisionOutcome = ClaimOutcome.APPROVED;
            claim.decisionAmount = new BigDecimal("4800.00");
            claim.decisionRationale = "The repair estimate is fair.";
            claim.decidedAt = Instant.parse("2026-12-01T10:15:30Z");
            claim.persist();
            return claim.id;
        });
    }

    static List<AuditEntry> statusChanges(AuditLog auditLog, UUID claimId) {
        return auditLog.entriesOf(claimId.toString()).stream().filter(e -> STATUS_CHANGE.equals(e.action()))
                .toList();
    }

    @Test
    void ac1ABankThatAcceptsMakesTheClaimPaid() {
        UUID claimId = approvedClaim();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(statusOf(claimId))
                .isEqualTo(ClaimStatus.PAID));
        assertThat(workflow.waitingInstance(claimId)).isEmpty();
    }

    @Test
    void ac3APaidClaimHasOneStatusChangeInTheAuditLog() {
        UUID claimId = approvedClaim();
        String outboxId = UUID.randomUUID().toString();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), outboxId);
        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), outboxId);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(statusOf(claimId))
                .isEqualTo(ClaimStatus.PAID));
        ClaimApprovedOffsets.awaitAllAcknowledged();
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            List<AuditEntry> changes = statusChanges(auditLog, claimId);
            assertThat(changes).hasSize(1);
            assertThat(changes.getFirst().details()).contains("PAID");
        });
    }

    static ClaimStatus statusOf(UUID claimId) {
        return QuarkusTransaction.requiringNew().call(() -> ((ClaimEntity) ClaimEntity.findById(claimId)).status);
    }
}
