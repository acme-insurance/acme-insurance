package org.acme.claims.payments;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.ClaimCleanup;
import org.acme.claims.ClaimEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An {@code APPROVED} claim with no payment stays {@code APPROVED}, and the recorder says so in a debug message that
 * holds the claim id only.
 */
@QuarkusTest
class ClaimPaymentRecorderNoPaymentLogTest {

    private static final String DESCRIPTION = "Hail dented the roof of my car";
    private static final String POLICY_NUMBER = "POL-123";

    @Inject
    ClaimPaymentRecorder recorder;

    private final List<LogRecord> records = new CopyOnWriteArrayList<>();
    private final Logger recorderLogger = Logger.getLogger(ClaimPaymentRecorder.class.getName());
    private final Handler handler = new Handler() {
        @Override
        public void publish(LogRecord record) {
            records.add(record);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };
    private Level previousLevel;

    @BeforeEach
    void setUp() {
        ClaimCleanup.deleteAll();
        previousLevel = recorderLogger.getLevel();
        recorderLogger.setLevel(Level.FINE);
        recorderLogger.addHandler(handler);
    }

    @AfterEach
    void tearDown() {
        recorderLogger.removeHandler(handler);
        recorderLogger.setLevel(previousLevel);
        ClaimCleanup.deleteAll();
    }

    private static UUID storeApproved() {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = POLICY_NUMBER;
            claim.registeredAt = Instant.now();
            claim.incidentDate = LocalDate.now().minusDays(2);
            claim.incidentType = IncidentType.HAIL;
            claim.description = DESCRIPTION;
            claim.status = ClaimStatus.APPROVED;
            claim.persist();
            return claim.id;
        });
    }

    private List<LogRecord> debugRecords() {
        return records.stream().filter(r -> r.getLevel().equals(Level.FINE)).toList();
    }

    private static String text(LogRecord record) {
        return new SimpleFormatter().formatMessage(record);
    }

    @Test
    void ac1ApprovedClaimWithoutPaymentStaysApprovedAndLogsItsId() {
        UUID id = storeApproved();

        recorder.record(id);

        ClaimStatus status = QuarkusTransaction.requiringNew().call(() -> ((ClaimEntity) ClaimEntity.findById(id)).status);
        assertThat(status).isEqualTo(ClaimStatus.APPROVED);
        assertThat(debugRecords()).extracting(ClaimPaymentRecorderNoPaymentLogTest::text)
                .anyMatch(t -> t.contains(id.toString()));
    }

    @Test
    void ac2TheMessageHoldsNoCustomerData() {
        UUID id = storeApproved();

        recorder.record(id);

        assertThat(debugRecords()).isNotEmpty();
        assertThat(debugRecords()).extracting(ClaimPaymentRecorderNoPaymentLogTest::text)
                .allSatisfy(t -> assertThat(t).doesNotContain(DESCRIPTION).doesNotContain(POLICY_NUMBER));
    }
}
