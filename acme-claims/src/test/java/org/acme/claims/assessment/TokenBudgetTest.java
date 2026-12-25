package org.acme.claims.assessment;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.ClaimAssessor;
import org.acme.claims.ClaimEntity;
import org.acme.claims.StuckAssessmentRecovery;
import org.acme.claims.llm.StubChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Token budget of a claim, with a budget of 100 tokens and a stub model that reports 60 tokens per call.
 */
@QuarkusTest
@TestProfile(TokenBudgetProfile.class)
class TokenBudgetTest {

    private static final String ESTIMATE_ANSWER = """
            {"garageName":"Carrosserie Martin","vehiclePlate":"AB-123-CD","currency":"EUR","total":100.00,
             "lineItems":[{"description":"Roof","amount":100.00}]}
            """;

    private static final String DAMAGE_ANSWER = """
            {"damageType":"HAIL","severity":"MODERATE","affectedParts":["roof","hood","windscreen"],
             "consistentWithDescription":true,"descriptionSteersModel":false,"rationale":"Many small round dents on horizontal surfaces."}
            """;

    private static final String FRAUD_ANSWER = """
            {"level":"MEDIUM","signals":["comprehensive cover added 21 days before the incident"],
             "rationale":"Recent cover change."}
            """;

    private static final String CUSTOMER_ANSWER = """
            {"valueTier":"HIGH","retentionRisk":"MEDIUM","summary":"Three contracts, long tenure."}
            """;

    @Inject
    ClaimAssessor assessor;

    @Inject
    StuckAssessmentRecovery recovery;

    @Inject
    StubChatModel model;

    @AfterEach
    void reset() {
        model.reset();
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

    private static String answerFor(String prompt) {
        if (prompt.contains("Extract the data of the garage estimate")) {
            return ESTIMATE_ANSWER;
        }
        if (prompt.contains("attached photos")) {
            return DAMAGE_ANSWER;
        }
        if (prompt.contains("score how suspicious")) {
            return FRAUD_ANSWER;
        }
        if (prompt.contains("what a customer is worth")) {
            return CUSTOMER_ANSWER;
        }
        throw new IllegalStateException("Unexpected prompt");
    }

    @Test
    void ac1ClaimFailsAfterTwoAgentCallsWithAReasonThatNamesTheBudget() {
        model.reportTokens(40, 20);
        model.answerWith(request -> answerFor(request.messages().toString()));
        UUID id = registered();

        assessor.assess(id);

        ClaimEntity claim = read(id);
        assertThat(claim.status).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failureStep).isEqualTo("fraud");
        assertThat(claim.failureReason).contains("token budget");
        assertThat(model.requests()).hasSize(2);
    }

    @Test
    void ac2ClaimWithASpentBudgetIsNotAssessedAgainWhenItsRetryTimeHasPassed() {
        model.reportTokens(40, 20);
        model.answerWith(request -> answerFor(request.messages().toString()));
        UUID id = registered();
        assessor.assess(id);
        QuarkusTransaction.requiringNew().run(() ->
                ((ClaimEntity) ClaimEntity.findById(id)).nextAttemptAt = Instant.now().minusSeconds(1));

        recovery.recover();

        assertThat(read(id).status).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(model.requests()).hasSize(2);
    }
}
