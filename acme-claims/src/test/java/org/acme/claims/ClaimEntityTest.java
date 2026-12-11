package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.api.claims.FraudLevel;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class ClaimEntityTest {

    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

    private static UUID store(String policyNumber, Instant registeredAt) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = policyNumber;
            claim.registeredAt = registeredAt;
            claim.incidentDate = LocalDate.of(2026, 11, 20);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damage";
            claim.status = ClaimStatus.REGISTERED;
            claim.persist();
            return claim.id;
        });
    }

    private static int countEarlier(UUID claimId, List<String> policies) {
        return QuarkusTransaction.requiringNew().call(() -> ClaimEntity.countEarlierOnPolicies(claimId, policies));
    }

    @Test
    void theFirstClaimHasNoEarlierClaim() {
        UUID a = store("EARLIER-1", T0);
        store("EARLIER-1", T0.plusSeconds(10));

        assertThat(countEarlier(a, List.of("EARLIER-1"))).isZero();
    }

    @Test
    void theSecondClaimHasOneEarlierClaim() {
        store("EARLIER-2", T0);
        UUID b = store("EARLIER-2", T0.plusSeconds(10));

        assertThat(countEarlier(b, List.of("EARLIER-2"))).isEqualTo(1);
    }

    @Test
    void earlierClaimsOnSeveralPoliciesAreAllCounted() {
        store("EARLIER-3A", T0);
        store("EARLIER-3B", T0.plusSeconds(5));
        store("EARLIER-3C", T0.plusSeconds(6));
        UUID later = store("EARLIER-3A", T0.plusSeconds(10));

        assertThat(countEarlier(later, List.of("EARLIER-3A", "EARLIER-3B"))).isEqualTo(2);
    }

    /**
     * Stores two claims with the same registration instant and returns their ids, the lower id first. The
     * order is the database order of the id column, read back with {@code order by id}.
     */
    private static List<UUID> storeTiedPair(String policyNumber) {
        store(policyNumber, T0);
        store(policyNumber, T0);
        return QuarkusTransaction.requiringNew().call(() -> ClaimEntity
                .<ClaimEntity>find("policyNumber = ?1 order by id", policyNumber).list().stream()
                .map(claim -> claim.id).toList());
    }

    @Test
    void ofTwoClaimsRegisteredAtTheSameInstantTheLowerIdHasNoEarlierClaim() {
        List<UUID> ids = storeTiedPair("TIE-1");

        assertThat(countEarlier(ids.get(0), List.of("TIE-1"))).isZero();
    }

    @Test
    void ofTwoClaimsRegisteredAtTheSameInstantTheHigherIdHasOneEarlierClaim() {
        List<UUID> ids = storeTiedPair("TIE-2");

        assertThat(countEarlier(ids.get(1), List.of("TIE-2"))).isEqualTo(1);
    }

    @Test
    void aTiedClaimDoesNotChangeTheCountOfClaimsWithDifferentInstants() {
        UUID earlier = store("TIE-3", T0.minusSeconds(10));
        UUID later = store("TIE-3", T0.plusSeconds(10));

        assertThat(countEarlier(earlier, List.of("TIE-3"))).isZero();
        assertThat(countEarlier(later, List.of("TIE-3"))).isEqualTo(1);
    }

    @Test
    void aMissingClaimFailsWithItsIdInTheMessage() {
        UUID missing = UUID.randomUUID();

        assertThatThrownBy(() -> countEarlier(missing, List.of("EARLIER-4")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(missing.toString());
    }

    @Test
    void anExistingClaimWithoutPoliciesHasNoEarlierClaim() {
        UUID id = store("EARLIER-5", T0);

        assertThat(countEarlier(id, List.of())).isZero();
    }

    private static ClaimStatus statusOf(UUID id) {
        return QuarkusTransaction.requiringNew().call(() -> ((ClaimEntity) ClaimEntity.findById(id)).status);
    }

    @Test
    void theSecondOfTwoConcurrentStatusChangesFailsWithAnOptimisticLockError() {
        UUID id = store("LOCK-1", T0);

        assertThatThrownBy(() -> QuarkusTransaction.requiringNew().run(() -> {
            ClaimEntity second = ClaimEntity.findById(id);
            QuarkusTransaction.requiringNew().run(() -> {
                ClaimEntity first = ClaimEntity.findById(id);
                first.status = ClaimStatus.ASSESSING;
            });
            second.status = ClaimStatus.ASSESSMENT_FAILED;
        })).satisfies(error -> {
            Throwable cause = error;
            while (cause != null && !(cause instanceof jakarta.persistence.OptimisticLockException)) {
                cause = cause.getCause();
            }
            assertThat(cause).as("an OptimisticLockException in the cause chain of %s", error).isNotNull();
        });
        assertThat(statusOf(id)).isEqualTo(ClaimStatus.ASSESSING);
    }

    private static UUID storeAt(String garage, FraudLevel level, Instant registeredAt) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "GARAGE-POLICY";
            claim.registeredAt = registeredAt;
            claim.incidentDate = LocalDate.of(2026, 11, 20);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damage";
            claim.status = ClaimStatus.AWAITING_ADJUSTER;
            claim.garageName = garage;
            claim.fraudLevel = level;
            claim.persist();
            return claim.id;
        });
    }

    private static int countSuspicious(UUID claimId, String garage) {
        return QuarkusTransaction.requiringNew().call(() -> ClaimEntity.countSuspiciousAtGarage(claimId, garage));
    }

    @Test
    void mediumAndHighClaimsAtTheSameGarageAreCountedIgnoringCaseAndSpaces() {
        storeAt("Carrosserie Martin", FraudLevel.MEDIUM, T0);
        storeAt("Carrosserie Martin", FraudLevel.HIGH, T0.plusSeconds(1));
        UUID current = storeAt(null, null, T0.plusSeconds(10));

        assertThat(countSuspicious(current, "carrosserie martin ")).isEqualTo(2);
    }

    @Test
    void lowClaimsAtTheGarageAndHighClaimsAtAnotherGarageAreNotCounted() {
        storeAt("Garage Low", FraudLevel.LOW, T0);
        storeAt("Garage Low", FraudLevel.LOW, T0.plusSeconds(1));
        storeAt("Garage Other", FraudLevel.HIGH, T0.plusSeconds(2));
        UUID current = storeAt(null, null, T0.plusSeconds(10));

        assertThat(countSuspicious(current, "Garage Low")).isZero();
    }

    @Test
    void aSuspiciousClaimRegisteredAfterTheAssessedClaimIsNotCounted() {
        UUID current = storeAt(null, null, T0);
        storeAt("Garage Late", FraudLevel.HIGH, T0.plusSeconds(10));

        assertThat(countSuspicious(current, "Garage Late")).isZero();
    }

    @Test
    void claimsWithoutAFraudLevelAreNotCounted() {
        storeAt("Garage Unscored", null, T0);
        UUID current = storeAt(null, null, T0.plusSeconds(10));

        assertThat(countSuspicious(current, "Garage Unscored")).isZero();
    }

    /**
     * Stores two suspicious claims at one garage with the same registration instant and returns their ids, the
     * lower id first, read back with {@code order by id}.
     */
    private static List<UUID> storeTiedSuspiciousPair(String garage) {
        storeAt(garage, FraudLevel.MEDIUM, T0);
        storeAt(garage, FraudLevel.HIGH, T0);
        return QuarkusTransaction.requiringNew().call(() -> ClaimEntity
                .<ClaimEntity>find("garageName = ?1 order by id", garage).list().stream()
                .map(claim -> claim.id).toList());
    }

    @Test
    void ofTwoSuspiciousClaimsRegisteredAtTheSameInstantTheHigherIdCountsOne() {
        List<UUID> ids = storeTiedSuspiciousPair("Garage Tie 1");

        assertThat(countSuspicious(ids.get(1), "Garage Tie 1")).isEqualTo(1);
    }

    @Test
    void ofTwoSuspiciousClaimsRegisteredAtTheSameInstantTheLowerIdCountsZero() {
        List<UUID> ids = storeTiedSuspiciousPair("Garage Tie 2");

        assertThat(countSuspicious(ids.get(0), "Garage Tie 2")).isZero();
    }

    @Test
    void aTiedSuspiciousClaimDoesNotChangeTheCountOfClaimsWithDifferentInstants() {
        UUID earlier = storeAt("Garage Tie 3", FraudLevel.HIGH, T0.minusSeconds(10));
        UUID later = storeAt("Garage Tie 3", FraudLevel.HIGH, T0.plusSeconds(10));

        assertThat(countSuspicious(earlier, "Garage Tie 3")).isZero();
        assertThat(countSuspicious(later, "Garage Tie 3")).isEqualTo(1);
    }

    @Test
    void aMissingClaimFailsTheSuspiciousCount() {
        UUID missing = UUID.randomUUID();

        assertThatThrownBy(() -> countSuspicious(missing, "Garage Missing"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(missing.toString());
    }

    @Test
    void aMissingClaimFailsTheSuspiciousCountWithoutAGarageName() {
        UUID missing = UUID.randomUUID();

        assertThatThrownBy(() -> countSuspicious(missing, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(missing.toString());
    }

    @Test
    void anExistingClaimWithoutAGarageNameHasNoSuspiciousClaims() {
        UUID current = storeAt(null, null, T0);

        assertThat(countSuspicious(current, null)).isZero();
    }
}
