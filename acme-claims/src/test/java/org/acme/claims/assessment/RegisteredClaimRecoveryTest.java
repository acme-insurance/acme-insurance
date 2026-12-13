package org.acme.claims.assessment;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.ClaimEntity;
import org.acme.claims.StuckAssessmentConfig;
import org.acme.claims.StuckAssessmentRecovery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestProfile(RegisteredClaimProfile.class)
class RegisteredClaimRecoveryTest {

    @Inject
    StuckAssessmentRecovery recovery;

    @Inject
    StuckAssessmentConfig config;

    @Inject
    StubEstimateExtractor estimates;

    @Inject
    FlakyClock clock;

    private final List<String> logs = new CopyOnWriteArrayList<>();
    private final Logger jobLogger = Logger.getLogger(StuckAssessmentRecovery.class.getName());
    private final Handler handler = new Handler() {
        @Override
        public void publish(LogRecord record) {
            logs.add(new java.util.logging.SimpleFormatter().formatMessage(record));
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };

    @BeforeEach
    void captureLogs() {
        jobLogger.addHandler(handler);
    }

    @AfterEach
    void reset() {
        jobLogger.removeHandler(handler);
        estimates.reset();
        clock.reset();
    }

    private UUID registered(Instant registeredAt) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = registeredAt;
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

    private Instant overdue(long extraDays) {
        return Instant.now().minus(config.assessmentTimeout()).minus(Duration.ofDays(extraDays)).minusSeconds(60);
    }

    private static ClaimStatus statusOf(UUID id) {
        return QuarkusTransaction.requiringNew().call(() -> ((ClaimEntity) ClaimEntity.findById(id)).status);
    }

    @Test
    void ac1ClaimRegisteredForTooLongIsAssessedAndRouted() {
        UUID id = registered(overdue(1));

        recovery.recover();

        assertThat(statusOf(id)).isIn(ClaimStatus.AWAITING_ADJUSTER, ClaimStatus.APPROVED);
    }

    @Test
    void ac2ClaimRegisteredForLessThanTheTimeoutIsUnchanged() {
        UUID id = registered(Instant.now().minusSeconds(5));

        recovery.recover();

        assertThat(statusOf(id)).isEqualTo(ClaimStatus.REGISTERED);
    }

    @Test
    void ac3TwoParallelRunsAssessTheClaimOnce() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 10; round++) {
                estimates.reset();
                UUID id = registered(overdue(1));
                CountDownLatch go = new CountDownLatch(1);
                List<Future<?>> runs = new ArrayList<>();
                for (int run = 0; run < 2; run++) {
                    runs.add(executor.submit(() -> {
                        go.await();
                        recovery.recover();
                        return null;
                    }));
                }
                go.countDown();
                for (Future<?> run : runs) {
                    run.get();
                }

                assertThat(estimates.calls()).as("agent calls in round %s", round).isEqualTo(1);
                assertThat(statusOf(id)).as("status in round %s", round)
                        .isIn(ClaimStatus.AWAITING_ADJUSTER, ClaimStatus.APPROVED);
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void ac4FailingStartLeavesTheClaimRegisteredLogsWithoutPiiAndGoesOn() {
        UUID first = registered(overdue(3));
        UUID second = registered(overdue(2));
        // Call 1 is the job reading the cutoff, call 2 is the start of the first claim.
        clock.failOnCall(2);

        recovery.recover();

        assertThat(statusOf(first)).isEqualTo(ClaimStatus.REGISTERED);
        assertThat(statusOf(second)).isIn(ClaimStatus.AWAITING_ADJUSTER, ClaimStatus.APPROVED);
        assertThat(logs).anyMatch(line -> line.contains(first.toString())
                && line.contains(FlakyClock.ClockFailure.class.getName()));
        assertThat(logs).noneMatch(line -> line.contains("Marie") || line.contains("Lilas"));

        // The claim is still overdue: remove it so later tests do not assess it.
        QuarkusTransaction.requiringNew().run(() -> ClaimEntity.deleteById(first));
    }
}
