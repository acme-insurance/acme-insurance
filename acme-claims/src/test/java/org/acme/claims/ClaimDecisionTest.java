package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import org.acme.api.claims.ClaimOutcome;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@QuarkusTest
class ClaimDecisionTest {

    @BeforeEach
    @AfterEach
    void clean() {
        QuarkusTransaction.requiringNew().run(() ->
                ClaimEntity.<ClaimEntity>listAll().forEach(ClaimEntity::delete));
    }

    private static UUID claimWithStatus(ClaimStatus status) {
        return claimWithProposal(status, Proposals.generous());
    }

    private static UUID claimWithProposal(ClaimStatus status, String proposalJson) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.parse("2026-11-21T10:00:00Z");
            claim.incidentDate = LocalDate.parse("2026-11-20");
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof";
            claim.status = status;
            claim.proposalJson = proposalJson;
            claim.persist();
            return claim.id;
        });
    }

    private static Map<String, Object> approval() {
        Map<String, Object> body = new HashMap<>();
        body.put("outcome", "APPROVED");
        body.put("amount", "4800.00");
        body.put("adjuster", "j.dupont");
        body.put("rationale", "Customer with three contracts, repair estimate is fair.");
        return body;
    }

    private static Map<String, Object> rejection() {
        Map<String, Object> body = new HashMap<>();
        body.put("outcome", "REJECTED");
        body.put("adjuster", "j.dupont");
        body.put("rationale", "The estimate does not match the damage.");
        return body;
    }

    private static ValidatableResponse post(UUID id, Map<String, Object> body) {
        return given().contentType(ContentType.JSON).body(body).when().post("/claims/{id}/decision", id).then();
    }

    private static ClaimResponse read(UUID id) {
        return given().when().get("/claims/{id}", id).then().statusCode(200).extract().as(ClaimResponse.class);
    }

    private static void assertUnchanged(UUID id, ClaimStatus status) {
        ClaimResponse claim = read(id);
        assertThat(claim.status()).isEqualTo(status);
        assertThat(claim.decision()).isNull();
    }

    @RepeatedTest(20)
    void ac3ApprovingAClaimThenCleaningUpNeverFails() {
        UUID id = claimWithStatus(ClaimStatus.AWAITING_ADJUSTER);

        post(id, approval()).statusCode(200);

        assertThatCode(ClaimCleanup::deleteAll).doesNotThrowAnyException();
    }

    @Test
    void ac1ApprovingAClaimAwaitingAnAdjusterStoresTheDecision() {
        UUID id = claimWithStatus(ClaimStatus.AWAITING_ADJUSTER);
        Instant before = Instant.now();

        ClaimResponse response = post(id, approval()).statusCode(200).extract().as(ClaimResponse.class);

        assertThat(response.status()).isEqualTo(ClaimStatus.APPROVED);
        ClaimResponse stored = read(id);
        assertThat(stored.status()).isEqualTo(ClaimStatus.APPROVED);
        assertThat(stored.decision().outcome()).isEqualTo(ClaimOutcome.APPROVED);
        assertThat(stored.decision().amount()).isEqualByComparingTo(new BigDecimal("4800.00"));
        assertThat(stored.decision().adjuster()).isEqualTo("j.dupont");
        assertThat(stored.decision().rationale()).isEqualTo("Customer with three contracts, repair estimate is fair.");
        assertThat(stored.decision().decidedAt()).isAfterOrEqualTo(before.minusSeconds(1));
    }

    @Test
    void ac1TheAmountMayDifferFromTheProposal() {
        UUID id = claimWithStatus(ClaimStatus.AWAITING_ADJUSTER);
        Map<String, Object> body = approval();
        body.put("amount", "1.00");

        post(id, body).statusCode(200);

        assertThat(read(id).decision().amount()).isEqualByComparingTo("1.00");
    }

    @Test
    void ac2AMissingOrBlankFieldIsRejected() {
        UUID id = claimWithStatus(ClaimStatus.AWAITING_ADJUSTER);
        for (String field : new String[] {"outcome", "adjuster", "rationale", "amount"}) {
            Map<String, Object> missing = approval();
            missing.remove(field);
            post(id, missing).statusCode(400);
            Map<String, Object> nulled = approval();
            nulled.put(field, null);
            post(id, nulled).statusCode(400);
        }
        for (String field : new String[] {"outcome", "adjuster", "rationale"}) {
            Map<String, Object> blank = approval();
            blank.put(field, "  ");
            post(id, blank).statusCode(400);
        }
        assertUnchanged(id, ClaimStatus.AWAITING_ADJUSTER);
    }

    @Test
    void ac2AnAmountOfZeroOrLessIsRejected() {
        UUID id = claimWithStatus(ClaimStatus.AWAITING_ADJUSTER);
        for (String amount : new String[] {"0", "0.00", "-1.00"}) {
            Map<String, Object> body = approval();
            body.put("amount", amount);
            post(id, body).statusCode(400);
        }
        assertUnchanged(id, ClaimStatus.AWAITING_ADJUSTER);
    }

    @Test
    void ac2AnUnknownOutcomeIsRejected() {
        UUID id = claimWithStatus(ClaimStatus.AWAITING_ADJUSTER);
        Map<String, Object> body = approval();
        body.put("outcome", "MAYBE");

        post(id, body).statusCode(400);
        assertUnchanged(id, ClaimStatus.AWAITING_ADJUSTER);
    }

    @Test
    void ac1RejectingAClaimAwaitingAnAdjusterStoresTheDecisionWithoutAmount() {
        UUID id = claimWithStatus(ClaimStatus.AWAITING_ADJUSTER);
        Instant before = Instant.now();

        ClaimResponse response = post(id, rejection()).statusCode(200).extract().as(ClaimResponse.class);

        assertThat(response.status()).isEqualTo(ClaimStatus.REJECTED);
        ClaimResponse stored = read(id);
        assertThat(stored.status()).isEqualTo(ClaimStatus.REJECTED);
        assertThat(stored.decision().outcome()).isEqualTo(ClaimOutcome.REJECTED);
        assertThat(stored.decision().amount()).isNull();
        assertThat(stored.decision().adjuster()).isEqualTo("j.dupont");
        assertThat(stored.decision().rationale()).isEqualTo("The estimate does not match the damage.");
        assertThat(stored.decision().decidedAt()).isAfterOrEqualTo(before.minusSeconds(1));
    }

    @Test
    void ac2ARejectionWithAnAmountGets400AndNothingChanges() {
        UUID id = claimWithStatus(ClaimStatus.AWAITING_ADJUSTER);
        Map<String, Object> body = rejection();
        body.put("amount", "4800.00");

        post(id, body).statusCode(400);

        assertUnchanged(id, ClaimStatus.AWAITING_ADJUSTER);
    }

    @Test
    void ac2ARejectionWithoutRationaleGets400() {
        UUID id = claimWithStatus(ClaimStatus.AWAITING_ADJUSTER);
        Map<String, Object> body = rejection();
        body.put("rationale", " ");

        post(id, body).statusCode(400);

        assertUnchanged(id, ClaimStatus.AWAITING_ADJUSTER);
    }

    @Test
    void ac3ADecidedClaimCannotBeRejected() {
        UUID id = claimWithStatus(ClaimStatus.AWAITING_ADJUSTER);
        post(id, approval()).statusCode(200);

        post(id, rejection()).statusCode(409);

        assertThat(read(id).decision().outcome()).isEqualTo(ClaimOutcome.APPROVED);
    }

    @Test
    void ac3ARejectionInAnyOtherStatusGets409() {
        UUID id = claimWithStatus(ClaimStatus.REGISTERED);

        post(id, rejection()).statusCode(409);

        assertUnchanged(id, ClaimStatus.REGISTERED);
    }

    @Test
    void ac2AnInvalidBodyGets400WhateverTheClaimStatus() {
        UUID registered = claimWithStatus(ClaimStatus.REGISTERED);
        UUID unknown = UUID.randomUUID();
        Map<String, Object> body = approval();
        body.put("amount", "0");

        post(registered, body).statusCode(400);
        post(unknown, body).statusCode(400);
        assertUnchanged(registered, ClaimStatus.REGISTERED);
    }

    @Test
    void ac3AClaimInAnyOtherStatusGets409AndIsUnchanged() {
        for (ClaimStatus status : ClaimStatus.values()) {
            if (status == ClaimStatus.AWAITING_ADJUSTER) {
                continue;
            }
            UUID id = claimWithStatus(status);

            post(id, approval()).statusCode(409);

            assertUnchanged(id, status);
        }
    }

    @Test
    void ac3ADecidedClaimCannotBeDecidedAgain() {
        UUID id = claimWithStatus(ClaimStatus.AWAITING_ADJUSTER);
        post(id, approval()).statusCode(200);
        Map<String, Object> second = approval();
        second.put("amount", "1.00");

        post(id, second).statusCode(409);

        assertThat(read(id).decision().amount()).isEqualByComparingTo("4800.00");
    }

    @Test
    void ac4AnUnknownClaimGets404AndNothingIsStored() {
        post(UUID.randomUUID(), approval()).statusCode(404);

        long count = QuarkusTransaction.requiringNew().call(() -> ClaimEntity.count());
        assertThat(count).isZero();
    }

    @Test
    void ac5AClaimWithoutDecisionShowsNone() {
        UUID id = claimWithStatus(ClaimStatus.AWAITING_ADJUSTER);

        assertThat(read(id).decision()).isNull();
    }

    @Test
    void ac1AnApprovalAboveTheEstimateGets400AndTheClaimIsUnchanged() {
        UUID id = claimWithProposal(ClaimStatus.AWAITING_ADJUSTER, Proposals.withEstimateTotal("5100.00", true));
        Map<String, Object> body = approval();
        body.put("amount", "5100.01");

        post(id, body).statusCode(400);

        assertUnchanged(id, ClaimStatus.AWAITING_ADJUSTER);
    }

    @Test
    void ac2AnApprovalEqualToTheEstimateIsAccepted() {
        UUID id = claimWithProposal(ClaimStatus.AWAITING_ADJUSTER, Proposals.withEstimateTotal("5100.00", true));
        Map<String, Object> body = approval();
        body.put("amount", "5100.00");

        post(id, body).statusCode(200);

        assertThat(read(id).status()).isEqualTo(ClaimStatus.APPROVED);
    }

    @Test
    void ac3AGoodwillApprovalIsAcceptedWhenCoverageIsDenied() {
        UUID id = claimWithProposal(ClaimStatus.AWAITING_ADJUSTER, Proposals.withEstimateTotal("5100.00", false));

        post(id, approval()).statusCode(200);

        assertThat(read(id).status()).isEqualTo(ClaimStatus.APPROVED);
    }
}
