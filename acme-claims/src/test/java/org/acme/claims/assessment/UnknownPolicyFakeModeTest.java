package org.acme.claims.assessment;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.ClaimAssessor;
import org.acme.claims.ClaimCleanup;
import org.acme.claims.ClaimEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * In {@code fake} mode an unknown policy is a final failure at the first attempt.
 */
@QuarkusTest
@TestProfile(AssessmentProfile.class)
class UnknownPolicyFakeModeTest {

    @Inject
    ClaimAssessor assessor;

    @AfterEach
    void clean() {
        ClaimCleanup.deleteAll();
    }

    @Test
    void ac4UnknownPolicyFailsAtTheFirstAttempt() {
        UUID id = QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-0000-0000";
            claim.registeredAt = Instant.now();
            claim.incidentDate = LocalDate.of(2026, 11, 20);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof";
            claim.documentIds = new ArrayList<>(
                    List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
            claim.status = ClaimStatus.REGISTERED;
            claim.persist();
            return claim.id;
        });

        assessor.assess(id);

        ClaimEntity claim = QuarkusTransaction.requiringNew().call(() -> ClaimEntity.<ClaimEntity>findById(id));
        assertThat(claim.status).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failureStep).isEqualTo("coverage");
        assertThat(claim.failureReason).isEqualTo("Unknown policy: CAR-0000-0000");
        assertThat(claim.assessmentAttempts).isEqualTo(1);
    }
}
