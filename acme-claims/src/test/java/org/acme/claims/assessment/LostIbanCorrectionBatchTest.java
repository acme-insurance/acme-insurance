package org.acme.claims.assessment;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.api.claims.PaymentStatus;
import org.acme.claims.ClaimEntity;
import org.acme.claims.StuckAssessmentConfig;
import org.acme.claims.payments.LostIbanCorrectionRecovery;
import org.acme.claims.payments.PaymentEntity;
import org.acme.claims.payments.SentCorrections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * One run of the lost-correction recovery signals at most {@code acme.claims.recovery-batch-size} claims, the ones
 * with the lowest claim ids. The profile sets the batch size to two and turns the scheduler off.
 */
@QuarkusTest
@TestProfile(RegisteredClaimProfile.class)
class LostIbanCorrectionBatchTest {

    @Inject
    LostIbanCorrectionRecovery recovery;

    @Inject
    StuckAssessmentConfig config;

    @Inject
    SentCorrections sent;

    @BeforeEach
    @AfterEach
    void clean() {
        QuarkusTransaction.requiringNew().run(() -> {
            PaymentEntity.deleteAll();
            ClaimEntity.delete("status", ClaimStatus.APPROVED);
        });
    }

    /**
     * Persists an approved claim whose payment the bank rejected.
     */
    private static UUID waiting() {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.parse("2026-11-21T10:00:00Z");
            claim.incidentDate = LocalDate.parse("2026-11-20");
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the car";
            claim.status = ClaimStatus.APPROVED;
            claim.persist();
            PaymentEntity payment = new PaymentEntity();
            payment.claimId = claim.id;
            payment.amount = new BigDecimal("4800.00");
            payment.currency = "EUR";
            payment.recordedAt = Instant.now();
            payment.status = PaymentStatus.REJECTED;
            payment.attempts = 1;
            payment.persist();
            return claim.id;
        });
    }

    private static List<UUID> waitingClaims(int count) {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add(waiting());
        }
        return ids.stream().sorted(Comparator.comparing(UUID::toString)).toList();
    }

    /**
     * Moves the claim out of the waiting state, as a payment that succeeds does.
     */
    private static void leaveWaiting(UUID claimId) {
        QuarkusTransaction.requiringNew().run(() -> ClaimEntity.update("status = ?1 where id = ?2",
                ClaimStatus.PAID, claimId));
    }

    /**
     * Waits until every given claim has received one signal.
     */
    private void awaitSignals(List<UUID> ids) {
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(ids).allMatch(id -> sent.countFor(id) == 1));
    }

    @Test
    void ac1OneRunSignalsOnlyTheBatchSizeLowestClaimIds() {
        List<UUID> ids = waitingClaims(4);

        recovery.recover();

        assertThat(config.recoveryBatchSize()).isEqualTo(2);
        awaitSignals(ids.subList(0, 2));
        assertThat(ids.subList(2, 4)).allMatch(id -> sent.countFor(id) == 0);
    }

    @Test
    void ac2NextRunSignalsTheNextClaims() {
        List<UUID> ids = waitingClaims(5);

        recovery.recover();
        ids.subList(0, 2).forEach(LostIbanCorrectionBatchTest::leaveWaiting);
        recovery.recover();

        awaitSignals(ids.subList(2, 4));
        assertThat(sent.countFor(ids.get(4))).isZero();
    }

    @Test
    void ac3FewerWaitingClaimsThanTheBatchSizeAreAllSignalled() {
        List<UUID> ids = waitingClaims(1);

        recovery.recover();

        awaitSignals(ids);
    }
}
