package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Checks that the scheduler itself runs {@link StuckAssessmentRecovery}: the tests never call {@code recover()}.
 */
@QuarkusTest
@TestProfile(SchedulerProfile.class)
class StuckAssessmentSchedulerTest {

    @Inject
    StuckAssessmentConfig config;

    private static UUID store(Instant assessingSince) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.now();
            claim.incidentDate = LocalDate.of(2026, 11, 20);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof";
            claim.status = ClaimStatus.ASSESSING;
            claim.assessingSince = assessingSince;
            claim.persist();
            return claim.id;
        });
    }

    private static ClaimStatus statusOf(UUID id) {
        return QuarkusTransaction.requiringNew().call(() -> ((ClaimEntity) ClaimEntity.findById(id)).status);
    }

    @Test
    void ac1ScheduledRunFailsAClaimAssessingPastTheTimeoutAndAc2LeavesARecentOneAlone() {
        UUID recent = store(Instant.now().minus(Duration.ofSeconds(5)));
        UUID overdue = store(Instant.now().minus(config.assessmentTimeout()).minusSeconds(60));

        // The overdue claim was stored after the recent one, so the run that fails it has also seen the recent one.
        await().until(() -> statusOf(overdue) == ClaimStatus.ASSESSMENT_FAILED);

        assertThat(config.recoveryInterval()).isEqualTo(Duration.ofSeconds(1));
        assertThat(statusOf(recent)).isEqualTo(ClaimStatus.ASSESSING);
    }
}
