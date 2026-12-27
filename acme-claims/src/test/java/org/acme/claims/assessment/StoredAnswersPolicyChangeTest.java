package org.acme.claims.assessment;

import dev.langchain4j.exception.RateLimitException;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.ClaimAssessor;
import org.acme.claims.ClaimEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A stored fraud answer is not used when the cover of the policy changed between two assessments.
 */
@QuarkusTest
@TestProfile(AssessmentProfile.class)
class StoredAnswersPolicyChangeTest {

    @Inject
    ClaimAssessor assessor;

    @Inject
    StubEstimateExtractor estimates;

    @Inject
    StubFraudScorer frauds;

    @Inject
    StubCustomerViewer customers;

    @Inject
    StubPolicyService policies;

    @BeforeEach
    @AfterEach
    void reset() {
        estimates.reset();
        frauds.reset();
        customers.reset();
        policies.reset();
    }

    @Test
    void ac5TheFraudAgentIsCalledWithTheNewFactsWhenTheCoverChanged() {
        customers.failWith(new RateLimitException("slow down"));
        UUID id = QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.now();
            claim.incidentDate = LocalDate.of(2026, 11, 20);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof, the hood and the windscreen";
            claim.documentIds = new ArrayList<>(
                    List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
            claim.status = ClaimStatus.REGISTERED;
            claim.persist();
            return claim.id;
        });

        assessor.assess(id);
        assertThat(frauds.cases()).hasSize(1);
        policies.denyCoverage();
        customers.reset();
        QuarkusTransaction.requiringNew().run(() ->
                ((ClaimEntity) ClaimEntity.findById(id)).nextAttemptAt = null);
        assessor.assess(id);

        assertThat(frauds.cases()).hasSize(2);
        assertThat(frauds.cases().get(1).daysSinceLastCoverChange())
                .isNotEqualTo(frauds.cases().get(0).daysSinceLastCoverChange());
        assertThat(estimates.calls()).isEqualTo(1);
    }
}
