package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class StuckAssessmentRecoveryTest {

    @Inject
    StuckAssessmentRecovery recovery;

    @Inject
    StuckAssessmentConfig config;

    private static UUID store(ClaimStatus status, Instant assessingSince) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.now();
            claim.incidentDate = LocalDate.of(2026, 11, 20);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof";
            claim.status = status;
            claim.assessingSince = assessingSince;
            // No attempt left: recovery fails the claim instead of assessing it again.
            claim.assessmentAttempts = Integer.MAX_VALUE;
            claim.persist();
            return claim.id;
        });
    }

    private static ClaimEntity read(UUID id) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = ClaimEntity.findById(id);
            claim.routingReasons.size();
            return claim;
        });
    }

    @Test
    void ac1ClaimAssessingForTooLongEndsFailedWithAFixedReason() {
        UUID id = store(ClaimStatus.ASSESSING, Instant.now().minus(config.assessmentTimeout()).minusSeconds(60));

        recovery.recover();

        ClaimEntity claim = read(id);
        assertThat(claim.status).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failureReason).isEqualTo("The assessment did not finish");
    }

    @Test
    void ac2ClaimAssessingForLessThanTheTimeoutIsUnchanged() {
        UUID id = store(ClaimStatus.ASSESSING, Instant.now().minus(Duration.ofSeconds(5)));

        recovery.recover();

        ClaimEntity claim = read(id);
        assertThat(claim.status).isEqualTo(ClaimStatus.ASSESSING);
        assertThat(claim.failureReason).isNull();
    }

    @Test
    void ac3ClaimInAnotherStatusIsUnchanged() {
        Instant old = Instant.now().minus(Duration.ofDays(1));
        UUID registered = store(ClaimStatus.REGISTERED, old);
        UUID awaiting = store(ClaimStatus.AWAITING_ADJUSTER, old);
        UUID failed = store(ClaimStatus.ASSESSMENT_FAILED, old);

        recovery.recover();

        assertThat(read(registered).status).isEqualTo(ClaimStatus.REGISTERED);
        assertThat(read(awaiting).status).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        ClaimEntity stillFailed = read(failed);
        assertThat(stillFailed.status).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(stillFailed.failureReason).isNull();
    }

    @Test
    void ac1ClaimAssessingWithoutAssessingSinceEndsFailedWithTheFixedReasonAndStep() {
        UUID id = store(ClaimStatus.ASSESSING, null);

        recovery.recover();

        ClaimEntity claim = read(id);
        assertThat(claim.status).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failureReason).isEqualTo("The assessment did not finish");
        assertThat(claim.failureStep).isEqualTo("assessment");
    }

    @Test
    void ac2ClaimAssessingWithinTheTimeoutIsUnchangedWhenOthersHaveNoAssessingSince() {
        UUID recent = store(ClaimStatus.ASSESSING, Instant.now().minus(Duration.ofSeconds(5)));
        store(ClaimStatus.ASSESSING, null);

        recovery.recover();

        ClaimEntity claim = read(recent);
        assertThat(claim.status).isEqualTo(ClaimStatus.ASSESSING);
        assertThat(claim.failureReason).isNull();
    }

    @Test
    void ac3ClaimInAnotherStatusWithoutAssessingSinceIsUnchanged() {
        UUID awaiting = store(ClaimStatus.AWAITING_ADJUSTER, null);
        UUID failed = store(ClaimStatus.ASSESSMENT_FAILED, null);

        recovery.recover();

        assertThat(read(awaiting).status).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        ClaimEntity stillFailed = read(failed);
        assertThat(stillFailed.status).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(stillFailed.failureReason).isNull();
    }
}
