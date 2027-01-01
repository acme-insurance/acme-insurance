package org.acme.claims.payments;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.claims.ClaimEntity;
import org.acme.claims.security.ClaimsSecurityProfile;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The payment consumer runs for the person of the event (ADR 0019), with security on.
 */
@QuarkusTest
@TestProfile(ClaimsSecurityProfile.class)
class ClaimApprovedOnBehalfOfTest {

    @Inject
    AuditLog auditLog;

    private static UUID approvedClaim() {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.parse("2026-11-21T10:00:00Z");
            claim.incidentDate = LocalDate.parse("2026-11-20");
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the car";
            claim.status = ClaimStatus.APPROVED;
            claim.persist();
            return claim.id;
        });
    }

    private List<AuditEntry> paidEntries(UUID claimId) {
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(auditLog.entriesOf(claimId.toString()))
                .extracting(AuditEntry::action).contains("status-change"));
        return auditLog.entriesOf(claimId.toString()).stream()
                .filter(entry -> entry.action().equals("status-change")).toList();
    }

    @Test
    void ac1TheEntriesNameThePersonAndTheWorkloadOfTheEvent() {
        UUID claimId = approvedClaim();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString(),
                Map.of("acme-on-behalf-of", "dupont", "acme-workload", "acme-claims"));

        assertThat(paidEntries(claimId)).isNotEmpty().allSatisfy(entry -> {
            assertThat(entry.onBehalfOf()).isEqualTo("dupont");
            assertThat(entry.workload()).isEqualTo("acme-claims");
        });
    }

    @Test
    void ac2AnEventWithoutHeadersIsProcessedWithoutPerson() {
        UUID claimId = approvedClaim();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());

        assertThat(paidEntries(claimId)).isNotEmpty().allSatisfy(entry -> {
            assertThat(entry.onBehalfOf()).isNull();
            assertThat(entry.workload()).isEqualTo("acme-claims");
        });
    }
}
