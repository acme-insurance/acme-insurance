package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import org.acme.api.claims.ClaimOutcome;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.DecidedClaimsSummaryResponse;
import org.acme.api.claims.FraudLevel;
import org.acme.api.claims.IncidentType;
import org.acme.api.claims.PaymentStatus;
import org.acme.claims.payments.PaymentEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code GET /claims/decided}: the summary of the decided claims of one garage, with a page size of two.
 */
@QuarkusTest
@TestProfile(PageOfTwoProfile.class)
class DecidedClaimsSummaryTest {

    private static final String GARAGE = "Carrosserie Martin";

    private static final Instant DECIDED = Instant.parse("2026-03-10T10:00:00Z");

    @BeforeEach
    @AfterEach
    void clean() {
        QuarkusTransaction.requiringNew().run(() -> PaymentEntity.deleteAll());
        ClaimCleanup.deleteAll();
    }

    private static UUID decided(String garage, ClaimStatus status, String amount, FraudLevel level,
            String adjuster, Instant decidedAt, List<String> reasons) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "POL-123";
            claim.registeredAt = decidedAt.minusSeconds(3600);
            claim.incidentDate = LocalDate.of(2026, 3, 1);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail dented the roof of my car";
            claim.status = status;
            claim.garageName = garage;
            claim.fraudLevel = level;
            claim.decisionOutcome = status == ClaimStatus.REJECTED ? ClaimOutcome.REJECTED : ClaimOutcome.APPROVED;
            claim.decisionAmount = amount == null ? null : new BigDecimal(amount);
            claim.decisionAdjuster = adjuster;
            claim.decisionRationale = "Because";
            claim.decidedAt = decidedAt;
            claim.routingReasons = new java.util.ArrayList<>(reasons);
            claim.persist();
            return claim.id;
        });
    }

    private static UUID approved(String garage, String amount, FraudLevel level, String adjuster, Instant at) {
        return decided(garage, ClaimStatus.APPROVED, amount, level, adjuster, at, List.of());
    }

    private static void pay(UUID claimId, String amount, PaymentStatus status) {
        QuarkusTransaction.requiringNew().run(() -> {
            PaymentEntity payment = new PaymentEntity();
            payment.claimId = claimId;
            payment.amount = new BigDecimal(amount);
            payment.currency = "EUR";
            payment.recordedAt = DECIDED;
            payment.status = status;
            payment.attempts = 1;
            payment.persist();
        });
    }

    private static DecidedClaimsSummaryResponse read(String query) {
        return given().when().get("/claims/decided" + query).then().statusCode(200)
                .extract().as(DecidedClaimsSummaryResponse.class);
    }

    @Test
    void ac1TheSummaryCountsTheClaimsOfTheGarageIgnoringCaseAndSpaces() {
        UUID a = approved(GARAGE, "100.00", FraudLevel.LOW, "automatic", DECIDED);
        approved(" CARROSSERIE MARTIN ", "200.50", FraudLevel.LOW, "automatic", DECIDED.plusSeconds(1));
        approved(GARAGE, "300.00", FraudLevel.LOW, "automatic", DECIDED.plusSeconds(2));
        approved("Garage Dupont", "999.00", FraudLevel.LOW, "automatic", DECIDED);
        pay(a, "100.00", PaymentStatus.PAID);

        DecidedClaimsSummaryResponse summary = read("?garage=carrosserie martin");

        assertThat(summary.decidedClaims()).isEqualTo(3);
        assertThat(summary.approvedClaims()).isEqualTo(3);
        assertThat(summary.rejectedClaims()).isZero();
        assertThat(summary.approvedAmount()).isEqualByComparingTo("600.50");
        assertThat(summary.paidAmount()).isEqualByComparingTo("100.00");
    }

    @Test
    void ac1ARejectedPaymentIsNotPaidAndARejectedClaimIsCounted() {
        UUID a = approved(GARAGE, "100.00", FraudLevel.LOW, "automatic", DECIDED);
        pay(a, "100.00", PaymentStatus.REJECTED);
        decided(GARAGE, ClaimStatus.REJECTED, null, FraudLevel.HIGH, "Alice", DECIDED, List.of("high fraud"));

        DecidedClaimsSummaryResponse summary = read("?garage=" + GARAGE);

        assertThat(summary.decidedClaims()).isEqualTo(2);
        assertThat(summary.rejectedClaims()).isEqualTo(1);
        assertThat(summary.approvedAmount()).isEqualByComparingTo("100.00");
        assertThat(summary.paidAmount()).isZero();
    }

    @Test
    void ac1NoMatchGivesAnEmptySummary() {
        DecidedClaimsSummaryResponse summary = read("?garage=Nobody");

        assertThat(summary.decidedClaims()).isZero();
        assertThat(summary.approvedAmount()).isZero();
        assertThat(summary.paidAmount()).isZero();
        assertThat(summary.claimsPerRoutingReason()).isEmpty();
        assertThat(summary.claimIds()).isEmpty();
    }

    @Test
    void ac2FraudLevelsAndDecisionMakersAreCounted() {
        approved(GARAGE, "100.00", FraudLevel.LOW, "automatic", DECIDED);
        decided(GARAGE, ClaimStatus.APPROVED, "100.00", FraudLevel.MEDIUM, "Alice", DECIDED,
                List.of("high amount", "medium fraud"));
        decided(GARAGE, ClaimStatus.APPROVED, "100.00", FraudLevel.MEDIUM, "Bob", DECIDED,
                List.of("medium fraud"));

        DecidedClaimsSummaryResponse summary = read("?garage=" + GARAGE);

        assertThat(summary.claimsPerFraudLevel()).containsEntry(FraudLevel.LOW, 1L)
                .containsEntry(FraudLevel.MEDIUM, 2L).containsEntry(FraudLevel.HIGH, 0L);
        assertThat(summary.automaticDecisions()).isEqualTo(1);
        assertThat(summary.adjusterDecisions()).isEqualTo(2);
        assertThat(summary.claimsWithRoutingReasons()).isEqualTo(2);
        assertThat(summary.claimsPerRoutingReason()).containsEntry("medium fraud", 2L)
                .containsEntry("high amount", 1L).hasSize(2);
    }

    @Test
    void ac3ClaimsDecidedOutsideTheDatesAreNotCountedAndTheLastDayIsIncluded() {
        approved(GARAGE, "100.00", FraudLevel.LOW, "automatic", Instant.parse("2026-03-09T23:59:59Z"));
        approved(GARAGE, "100.00", FraudLevel.LOW, "automatic", Instant.parse("2026-03-10T00:00:00Z"));
        approved(GARAGE, "100.00", FraudLevel.LOW, "automatic", Instant.parse("2026-03-11T23:59:59Z"));
        approved(GARAGE, "100.00", FraudLevel.LOW, "automatic", Instant.parse("2026-03-12T00:00:00Z"));

        assertThat(read("?garage=" + GARAGE + "&from=2026-03-10&to=2026-03-11").decidedClaims()).isEqualTo(2);
        assertThat(read("?garage=" + GARAGE + "&from=2026-03-10").decidedClaims()).isEqualTo(3);
        assertThat(read("?garage=" + GARAGE + "&to=2026-03-10").decidedClaims()).isEqualTo(2);
    }

    @Test
    void ac2TheIncidentTypeKeepsOnlyClaimsOfThatType() {
        approved(GARAGE, "100.00", FraudLevel.LOW, "automatic", DECIDED);

        assertThat(read("?garage=" + GARAGE + "&incidentType=HAIL").decidedClaims()).isEqualTo(1);
    }

    @Test
    void ac3AClaimStillAwaitingAnAdjusterIsNotCounted() {
        approved(GARAGE, "100.00", FraudLevel.LOW, "automatic", DECIDED);
        QuarkusTransaction.requiringNew().run(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "POL-123";
            claim.registeredAt = DECIDED;
            claim.incidentDate = LocalDate.of(2026, 3, 1);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail dented the roof of my car";
            claim.status = ClaimStatus.AWAITING_ADJUSTER;
            claim.garageName = GARAGE;
            claim.fraudLevel = FraudLevel.HIGH;
            claim.persist();
        });

        DecidedClaimsSummaryResponse summary = read("?garage=" + GARAGE);

        assertThat(summary.decidedClaims()).isEqualTo(1);
        assertThat(summary.claimsPerFraudLevel()).containsEntry(FraudLevel.HIGH, 0L);
    }

    @Test
    void ac4OnlyTheIdsArePagedOldestDecisionFirst() {
        UUID oldest = approved(GARAGE, "100.00", FraudLevel.LOW, "automatic", DECIDED);
        UUID middle = approved(GARAGE, "100.00", FraudLevel.LOW, "automatic", DECIDED.plusSeconds(1));
        UUID newest = approved(GARAGE, "100.00", FraudLevel.LOW, "automatic", DECIDED.plusSeconds(2));

        DecidedClaimsSummaryResponse first = read("?garage=" + GARAGE);
        DecidedClaimsSummaryResponse second = read("?garage=" + GARAGE + "&page=1");

        assertThat(first.claimIds()).containsExactly(oldest, middle);
        assertThat(second.claimIds()).containsExactly(newest);
        assertThat(second.page()).isEqualTo(1);
        assertThat(second.decidedClaims()).isEqualTo(3);
        assertThat(second.approvedAmount()).isEqualByComparingTo("300.00");
    }

    @Test
    void ac1AdjusterClaimIdsHoldsOnlyTheClaimDecidedByAnAdjuster() {
        approved(GARAGE, "100.00", FraudLevel.LOW, "automatic", DECIDED);
        UUID byAdjuster = approved(GARAGE, "100.00", FraudLevel.MEDIUM, "Alice", DECIDED.plusSeconds(1));

        DecidedClaimsSummaryResponse summary = read("?garage=" + GARAGE);

        assertThat(summary.adjusterClaimIds()).containsExactly(byAdjuster);
    }

    @Test
    void ac2AdjusterClaimIdsIsEmptyWhenEveryDecisionIsAutomatic() {
        approved(GARAGE, "100.00", FraudLevel.LOW, "automatic", DECIDED);
        approved(GARAGE, "100.00", FraudLevel.LOW, "automatic", DECIDED.plusSeconds(1));

        assertThat(read("?garage=" + GARAGE).adjusterClaimIds()).isEmpty();
    }

    @Test
    void ac3AdjusterClaimIdsHoldsOnlyIdsOfTheSamePage() {
        UUID first = approved(GARAGE, "100.00", FraudLevel.LOW, "Alice", DECIDED);
        approved(GARAGE, "100.00", FraudLevel.LOW, "automatic", DECIDED.plusSeconds(1));
        UUID third = approved(GARAGE, "100.00", FraudLevel.LOW, "Bob", DECIDED.plusSeconds(2));

        DecidedClaimsSummaryResponse page0 = read("?garage=" + GARAGE);
        DecidedClaimsSummaryResponse page1 = read("?garage=" + GARAGE + "&page=1");

        assertThat(page0.adjusterClaimIds()).containsExactly(first).isSubsetOf(page0.claimIds());
        assertThat(page1.adjusterClaimIds()).containsExactly(third).isSubsetOf(page1.claimIds());
    }

    @Test
    void ac5NoGarageIsRejected() {
        given().when().get("/claims/decided").then().statusCode(400);
        given().queryParam("garage", " ").when().get("/claims/decided").then().statusCode(400);
    }

    @Test
    void ac5AGarageOver200CharactersIsRejected() {
        given().when().get("/claims/decided?garage=" + "g".repeat(201)).then().statusCode(400);
        given().when().get("/claims/decided?garage=" + "g".repeat(200)).then().statusCode(200);
    }

    @Test
    void ac5ABadDateOrPageIsRejected() {
        given().when().get("/claims/decided?garage=g&from=yesterday").then().statusCode(400);
        given().when().get("/claims/decided?garage=g&to=2026-13-01").then().statusCode(400);
        given().when().get("/claims/decided?garage=g&page=-1").then().statusCode(400);
        given().when().get("/claims/decided?garage=g&incidentType=FLOOD").then().statusCode(400);
    }

    @Test
    void ac5ADateBeyondYear9999IsRejected() {
        given().when().get("/claims/decided?garage=g&to=+999999999-12-31").then().statusCode(400);
        given().when().get("/claims/decided?garage=g&from=+999999999-12-31").then().statusCode(400);
        given().when().get("/claims/decided?garage=g&to=9999-12-31").then().statusCode(200);
    }
}
