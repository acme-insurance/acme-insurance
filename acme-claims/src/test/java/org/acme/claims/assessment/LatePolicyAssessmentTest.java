package org.acme.claims.assessment;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.AssessmentRetryConfig;
import org.acme.claims.ClaimAssessor;
import org.acme.claims.ClaimCleanup;
import org.acme.claims.ClaimEntity;
import org.acme.claims.policy.CoverageRow;
import org.acme.claims.policy.CustomerRow;
import org.acme.claims.policy.PolicyRow;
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
 * A claim whose policy has not reached the read tables yet is assessed again later, in {@code view} mode.
 */
@QuarkusTest
@TestProfile(ViewModeProfile.class)
class LatePolicyAssessmentTest {

    private static final String POLICY_NUMBER = "CAR-2024-0042";

    @Inject
    ClaimAssessor assessor;

    @Inject
    AssessmentRetryConfig retry;

    @Inject
    StubEstimateExtractor estimates;

    @Inject
    StubDamageAssessor damages;

    @BeforeEach
    void clean() {
        ClaimCleanup.deleteAll();
        deletePolicy();
        estimates.reset();
        damages.reset();
    }

    @AfterEach
    void cleanAfter() {
        ClaimCleanup.deleteAll();
        deletePolicy();
    }

    private static void deletePolicy() {
        QuarkusTransaction.requiringNew().run(() -> {
            CoverageRow.delete("policyNumber", POLICY_NUMBER);
            PolicyRow.delete("number", POLICY_NUMBER);
            CustomerRow.delete("customerId", "C-1001");
        });
    }

    private static void policyArrives() {
        QuarkusTransaction.requiringNew().run(() -> {
            long lsn = Long.MAX_VALUE / 2;
            CustomerRow customer = new CustomerRow();
            customer.customerId = "C-1001";
            customer.firstName = "Marie";
            customer.lastName = "Laurent";
            customer.customerSince = LocalDate.of(2014, 3, 1);
            customer.sourceLsn = lsn;
            customer.persist();
            PolicyRow policy = new PolicyRow();
            policy.number = POLICY_NUMBER;
            policy.customerId = "C-1001";
            policy.type = "CAR";
            policy.region = "FR-69";
            policy.startDate = LocalDate.of(2024, 5, 1);
            policy.endDate = LocalDate.of(2027, 4, 30);
            policy.deductible = 300;
            policy.coverLimit = 18000;
            policy.sourceLsn = lsn;
            policy.sourceTsMs = Instant.now().toEpochMilli();
            policy.persist();
            CoverageRow cover = new CoverageRow();
            cover.policyNumber = POLICY_NUMBER;
            cover.name = "COMPREHENSIVE";
            cover.since = LocalDate.of(2024, 5, 1);
            cover.sourceLsn = lsn;
            cover.persist();
        });
    }

    private static UUID registered() {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = POLICY_NUMBER;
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
    }

    private static ClaimEntity read(UUID id) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = ClaimEntity.findById(id);
            claim.routingReasons.size();
            return claim;
        });
    }

    private static void retryTimeHasCome(UUID id) {
        QuarkusTransaction.requiringNew().run(() ->
                ((ClaimEntity) ClaimEntity.findById(id)).nextAttemptAt = null);
    }

    @Test
    void ac1ClaimWithoutPolicyIsRegisteredWithTheTimeOfItsNextAttempt() {
        UUID id = registered();

        assessor.assess(id);

        ClaimEntity claim = read(id);
        assertThat(claim.status).isEqualTo(ClaimStatus.REGISTERED);
        assertThat(claim.nextAttemptAt).isAfter(Instant.now());
        assertThat(claim.failureStep).isNull();
    }

    @Test
    void ac2ClaimGetsAProposalWhenThePolicyArrivedAndAgentsAreNotCalledAgain() {
        UUID id = registered();
        assessor.assess(id);
        policyArrives();
        retryTimeHasCome(id);

        assessor.assess(id);

        ClaimEntity claim = read(id);
        assertThat(claim.status).isIn(ClaimStatus.AWAITING_ADJUSTER, ClaimStatus.APPROVED);
        assertThat(claim.proposalJson).isNotNull();
        assertThat(estimates.calls()).isEqualTo(1);
        assertThat(damages.calls()).isEqualTo(1);
    }

    @Test
    void ac3ClaimFailsAtCoverageWhenThePolicyNeverArrives() {
        UUID id = registered();

        assessor.assess(id);
        for (int attempt = 1; attempt < retry.maxAssessmentAttempts(); attempt++) {
            assertThat(read(id).status).isEqualTo(ClaimStatus.REGISTERED);
            retryTimeHasCome(id);
            assessor.assess(id);
        }

        ClaimEntity claim = read(id);
        assertThat(claim.status).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failureStep).isEqualTo("coverage");
        assertThat(claim.failureReason).isEqualTo("Unknown policy: " + POLICY_NUMBER);
        assertThat(claim.assessmentAttempts).isEqualTo(retry.maxAssessmentAttempts());
    }
}
