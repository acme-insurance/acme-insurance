package org.acme.claims.assessment;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.AssessmentRetryConfig;
import org.acme.claims.ClaimEntity;
import org.acme.claims.StuckAssessmentRecovery;
import org.acme.claims.ClaimAssessor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A claim whose token usage cannot be read before an agent step: its reason, its retry and its log line.
 */
@QuarkusTest
@TestProfile(RegisteredClaimProfile.class)
class UsageReadFailureTest {

    @Inject
    ClaimAssessor assessor;

    @Inject
    StuckAssessmentRecovery recovery;

    @Inject
    AssessmentRetryConfig retryConfig;

    @Inject
    FailingUsageReport usage;

    private final List<String> logs = new CopyOnWriteArrayList<>();
    private final Logger rootLogger = Logger.getLogger("");
    private final Handler handler = new Handler() {
        @Override
        public void publish(LogRecord record) {
            logs.add(new SimpleFormatter().formatMessage(record));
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
        rootLogger.addHandler(handler);
    }

    @AfterEach
    void restore() {
        rootLogger.removeHandler(handler);
        usage.reset();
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

    private static ClaimEntity read(UUID id) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = ClaimEntity.findById(id);
            claim.routingReasons.size();
            return claim;
        });
    }

    @Test
    void ac1DatabaseErrorFailsTheClaimWithAFixedReasonAboutTheTokenUsage() {
        usage.failWith(new FailingUsageReport.ReadFailure());
        UUID id = registered();

        assessor.assess(id);

        ClaimEntity claim = read(id);
        assertThat(claim.status).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failureReason).isEqualTo("The token usage of the claim could not be read");
        assertThat(claim.failureReason).isNotEqualTo("The estimate could not be extracted");
    }

    @Test
    void ac2TransientReadFailureIsAssessedAgainWhenTheRetryTimeHasPassed() {
        usage.failWith(new RuntimeException(new IOException("connection reset")));
        UUID id = registered();

        assessor.assess(id);

        ClaimEntity waiting = read(id);
        assertThat(waiting.status).isEqualTo(ClaimStatus.REGISTERED);
        assertThat(waiting.assessmentAttempts).isEqualTo(1);
        assertThat(waiting.nextAttemptAt).isAfter(Instant.now());

        usage.reset();
        QuarkusTransaction.requiringNew().run(() ->
                ((ClaimEntity) ClaimEntity.findById(id)).nextAttemptAt = Instant.now().minusSeconds(1));
        recovery.recover();

        ClaimEntity done = read(id);
        assertThat(done.status).isIn(ClaimStatus.AWAITING_ADJUSTER, ClaimStatus.APPROVED);
        assertThat(done.failureStep).isNull();
    }

    @Test
    void ac3TheLogLineHoldsTheExceptionClassButNoMessage() {
        usage.failWith(new FailingUsageReport.ReadFailure());
        UUID id = registered();

        assessor.assess(id);

        assertThat(logs).filteredOn(line -> line.contains(id.toString()) && line.contains("token usage"))
                .isNotEmpty()
                .allSatisfy(line -> assertThat(line).doesNotContain("Marie Dupont"));
        assertThat(logs).anySatisfy(line -> {
            assertThat(line).contains("token usage");
            assertThat(line).contains(FailingUsageReport.ReadFailure.class.getName());
        });
    }
}
