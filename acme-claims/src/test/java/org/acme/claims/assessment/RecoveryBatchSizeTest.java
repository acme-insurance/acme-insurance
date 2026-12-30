package org.acme.claims.assessment;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import io.smallrye.config.validator.BeanValidationConfigValidatorImpl;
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
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks that one run of the recovery job assesses at most {@code acme.claims.recovery-batch-size} claims.
 */
@QuarkusTest
@TestProfile(RegisteredClaimProfile.class)
class RecoveryBatchSizeTest {

    @Inject
    StuckAssessmentRecovery recovery;

    @Inject
    StuckAssessmentConfig config;

    @Inject
    StubEstimateExtractor estimates;

    @BeforeEach
    @AfterEach
    void clean() {
        estimates.reset();
        QuarkusTransaction.requiringNew().run(() ->
                ClaimEntity.delete("status", ClaimStatus.REGISTERED));
    }

    private UUID registered(long daysOverdue) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.now().minus(config.assessmentTimeout())
                    .minus(Duration.ofDays(daysOverdue)).minusSeconds(60);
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

    private static boolean stillRegistered(UUID id) {
        return QuarkusTransaction.requiringNew().call(
                () -> ((ClaimEntity) ClaimEntity.findById(id)).status == ClaimStatus.REGISTERED);
    }

    @Test
    void ac1OneRunAssessesOnlyTheBatchSizeOldestFirst() {
        UUID newest = registered(1);
        UUID oldest = registered(4);
        UUID third = registered(2);
        UUID second = registered(3);

        recovery.recover();

        assertThat(config.recoveryBatchSize()).isEqualTo(2);
        assertThat(stillRegistered(oldest)).isFalse();
        assertThat(stillRegistered(second)).isFalse();
        assertThat(stillRegistered(third)).isTrue();
        assertThat(stillRegistered(newest)).isTrue();
    }

    @Test
    void ac2NextRunAssessesTheRemainingClaims() {
        List<UUID> ids = List.of(registered(1), registered(2), registered(3), registered(4), registered(5));

        recovery.recover();

        assertThat(ids.subList(0, 3)).allMatch(RecoveryBatchSizeTest::stillRegistered);

        recovery.recover();

        assertThat(ids.subList(0, 1)).allMatch(RecoveryBatchSizeTest::stillRegistered);
        assertThat(ids.subList(1, 5)).noneMatch(RecoveryBatchSizeTest::stillRegistered);

        recovery.recover();

        assertThat(ids).noneMatch(RecoveryBatchSizeTest::stillRegistered);
    }

    @Test
    void ac3FewerOverdueClaimsThanTheBatchSizeAreAllAssessed() {
        UUID only = registered(1);

        recovery.recover();

        assertThat(stillRegistered(only)).isFalse();
    }

    @Test
    void ac4BatchSizeBelowOneFailsValidationAndNamesTheProperty() {
        for (var value : List.of("0", "-3")) {
            assertThatThrownBy(() -> new SmallRyeConfigBuilder()
                    .withValidator(new BeanValidationConfigValidatorImpl())
                    .withSources(new PropertiesConfigSource(
                            Map.of("acme.claims.assessment-timeout", "PT10M", "acme.claims.recovery-interval", "PT1M",
                                    "acme.claims.recovery-batch-size", value), "test", 100))
                    .withMapping(StuckAssessmentConfig.class)
                    .build()).hasMessageContaining("acme.claims.recovery-batch-size");
        }
    }
}
