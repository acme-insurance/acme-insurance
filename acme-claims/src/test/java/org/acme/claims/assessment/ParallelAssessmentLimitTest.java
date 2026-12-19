package org.acme.claims.assessment;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.signals.Signal;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import io.smallrye.config.validator.BeanValidationConfigValidatorImpl;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.AssessmentLimitConfig;
import org.acme.claims.ClaimEntity;
import org.acme.claims.ClaimRegistered;
import org.acme.claims.StuckAssessmentRecovery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

/**
 * Checks {@code acme.claims.max-parallel-assessments}: the limit is two in this profile.
 */
@QuarkusTest
@TestProfile(ParallelLimitProfile.class)
class ParallelAssessmentLimitTest {

    @Inject
    Signal<ClaimRegistered> registeredSignal;

    @Inject
    StubEstimateExtractor estimates;

    @Inject
    StuckAssessmentRecovery recovery;

    @Inject
    AssessmentLimitConfig config;

    private final CountDownLatch gate = new CountDownLatch(1);

    @BeforeEach
    @AfterEach
    void clean() {
        gate.countDown();
        await().until(() -> QuarkusTransaction.requiringNew().call(() ->
                ClaimEntity.count("status", ClaimStatus.ASSESSING) == 0));
        estimates.reset();
        QuarkusTransaction.requiringNew().run(() -> ClaimEntity.delete("status", ClaimStatus.REGISTERED));
    }

    private static UUID registered(Instant registeredAt) {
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

    private static ClaimStatus statusOf(UUID id) {
        return QuarkusTransaction.requiringNew().call(() -> ((ClaimEntity) ClaimEntity.findById(id)).status);
    }

    private static long count(ClaimStatus status) {
        return QuarkusTransaction.requiringNew().call(() -> ClaimEntity.count("status", status));
    }

    private List<UUID> registerFive() {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(registered(Instant.now()));
        }
        ids.forEach(id -> registeredSignal.publish(new ClaimRegistered(id)));
        return ids;
    }

    @Test
    void ac1OnlyTheLimitStartsAndTheOthersStayRegistered() {
        estimates.waitFor(gate);

        registerFive();

        await().until(() -> estimates.calls() == 2);
        assertThat(count(ClaimStatus.ASSESSING)).isEqualTo(2);
        assertThat(count(ClaimStatus.REGISTERED)).isEqualTo(3);
    }

    @Test
    void ac2AllEndAndNeverMoreThanTheLimitRanTogether() {
        estimates.waitFor(gate);
        List<UUID> ids = registerFive();
        await().until(() -> estimates.calls() == 2);

        gate.countDown();

        await().until(() -> ids.stream().allMatch(id -> statusOf(id) != ClaimStatus.REGISTERED
                && statusOf(id) != ClaimStatus.ASSESSING));
        assertThat(estimates.calls()).isEqualTo(5);
        assertThat(estimates.peak()).isEqualTo(2);
    }

    @Test
    void ac3ASlotIsGivenBackWhenAnAssessmentFails() {
        estimates.failWith(new IllegalStateException("model down"));
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            ids.add(registered(Instant.now()));
        }
        ids.forEach(id -> registeredSignal.publish(new ClaimRegistered(id)));

        await().until(() -> ids.stream().allMatch(id -> statusOf(id) == ClaimStatus.ASSESSMENT_FAILED));
        assertThat(estimates.calls()).isEqualTo(4);
    }

    @Test
    void ac4AWaitingClaimPickedByTheRecoveryJobIsAssessedOnce() {
        estimates.waitFor(gate);
        UUID first = registered(Instant.now());
        UUID second = registered(Instant.now());
        registeredSignal.publish(new ClaimRegistered(first));
        registeredSignal.publish(new ClaimRegistered(second));
        await().until(() -> estimates.calls() == 2);
        UUID waiting = registered(Instant.now().minus(Duration.ofDays(1)));
        registeredSignal.publish(new ClaimRegistered(waiting));
        Thread recoveryRun = Thread.ofPlatform().start(recovery::recover);

        gate.countDown();

        await().until(() -> statusOf(waiting) != ClaimStatus.REGISTERED
                && statusOf(waiting) != ClaimStatus.ASSESSING);
        await().until(() -> !recoveryRun.isAlive());
        assertThat(estimates.calls()).isEqualTo(3);
    }

    @Test
    void ac5LimitBelowOneFailsValidationAndNamesTheProperty() {
        assertThat(config.maxParallelAssessments()).isEqualTo(2);
        for (var value : List.of("0", "-3")) {
            assertThatThrownBy(() -> new SmallRyeConfigBuilder()
                    .withValidator(new BeanValidationConfigValidatorImpl())
                    .withSources(new PropertiesConfigSource(
                            Map.of("acme.claims.max-parallel-assessments", value), "test", 100))
                    .withMapping(AssessmentLimitConfig.class)
                    .build()).hasMessageContaining("acme.claims.max-parallel-assessments");
        }
    }
}
