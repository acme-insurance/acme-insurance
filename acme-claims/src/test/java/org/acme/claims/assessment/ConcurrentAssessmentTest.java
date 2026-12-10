package org.acme.claims.assessment;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.ClaimAssessor;
import org.acme.claims.ClaimEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestProfile(AssessmentProfile.class)
class ConcurrentAssessmentTest {

    private static final int ROUNDS = 20;

    @Inject
    ClaimAssessor assessor;

    @Inject
    StubEstimateExtractor estimates;

    @AfterEach
    void resetStubs() {
        estimates.reset();
    }

    private static UUID registered() {
        return QuarkusTransaction.requiringNew().call(() -> {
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
    }

    private static ClaimStatus statusOf(UUID id) {
        return QuarkusTransaction.requiringNew().call(() -> ((ClaimEntity) ClaimEntity.findById(id)).status);
    }

    @Test
    void twoSimultaneousAssessmentsCallTheAgentsOnceAndEndInAProposedStatus() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < ROUNDS; round++) {
                estimates.reset();
                UUID id = registered();
                CountDownLatch go = new CountDownLatch(1);
                List<Future<?>> runs = new ArrayList<>();
                for (int run = 0; run < 2; run++) {
                    runs.add(executor.submit(() -> {
                        go.await();
                        assessor.assess(id);
                        return null;
                    }));
                }
                go.countDown();
                for (Future<?> run : runs) {
                    run.get();
                }

                assertThat(estimates.calls()).as("agent calls in round %s", round).isEqualTo(1);
                assertThat(statusOf(id)).as("status in round %s", round)
                        .isIn(ClaimStatus.AWAITING_ADJUSTER, ClaimStatus.READY_FOR_AUTO_DECISION);
            }
        } finally {
            executor.shutdownNow();
        }
    }
}
