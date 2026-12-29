package org.acme.claims.assessment;

import org.acme.llm.StubChatModel;
import dev.langchain4j.exception.RateLimitException;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.AssessmentRetryConfig;
import org.acme.claims.ClaimAssessor;
import org.acme.claims.ClaimEntity;
import org.acme.claims.StuckAssessmentRecovery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Retry of an assessment that failed for a transient model error, with the stub chat model.
 */
@QuarkusTest
class AssessmentRetryAssessmentTest {

    private static final String ESTIMATE_ANSWER = """
            {"garageName":"Carrosserie Martin","vehiclePlate":"AB-123-CD","currency":"EUR","total":5100.00,
             "lineItems":[{"description":"Roof","amount":5100.00}]}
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
    AssessmentRetryConfig config;

    @Inject
    StubChatModel model;

    @AfterEach
    void reset() {
        model.reset();
    }

    private static UUID registered(Instant registeredAt, Instant nextAttemptAt, int attempts) {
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
            claim.nextAttemptAt = nextAttemptAt;
            claim.assessmentAttempts = attempts;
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

    private static void retryTimeHasCome(UUID id) {
        QuarkusTransaction.requiringNew().run(() ->
                ((ClaimEntity) ClaimEntity.findById(id)).nextAttemptAt = Instant.now().minusSeconds(1));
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
    void ac1ClaimIsAssessedWhenTheRetryTimeHasComeAfterARateLimit() {
        AtomicInteger calls = new AtomicInteger();
        model.answerWith(request -> {
            if (calls.incrementAndGet() == 1) {
                throw new RateLimitException("slow down");
            }
            return answerFor(request.messages().toString());
        });
        UUID id = registered(Instant.now(), null, 0);

        assessor.assess(id);

        ClaimEntity waiting = read(id);
        assertThat(waiting.status).isEqualTo(ClaimStatus.REGISTERED);
        assertThat(waiting.assessmentAttempts).isEqualTo(1);
        assertThat(waiting.nextAttemptAt).isAfter(Instant.now());

        retryTimeHasCome(id);
        recovery.recover();

        ClaimEntity done = read(id);
        assertThat(done.status).isIn(ClaimStatus.AWAITING_ADJUSTER, ClaimStatus.APPROVED);
        assertThat(done.proposalJson).isNotNull();
        assertThat(done.failureStep).isNull();
    }

    @Test
    void ac2ARateLimitAtTheCustomerStepSendsTheClaimBackToRegistered() {
        model.answerWith(request -> {
            String prompt = request.messages().toString();
            if (prompt.contains("what a customer is worth")) {
                throw new RateLimitException("slow down");
            }
            return answerFor(prompt);
        });
        UUID id = registered(Instant.now(), null, 0);

        assessor.assess(id);

        ClaimEntity waiting = read(id);
        assertThat(waiting.status).isEqualTo(ClaimStatus.REGISTERED);
        assertThat(waiting.assessmentAttempts).isEqualTo(1);
        assertThat(waiting.nextAttemptAt).isAfter(Instant.now());
        assertThat(waiting.failureStep).isNull();
    }

    @Test
    void ac2ClaimFailsWithTheFailedStepAfterExactlyTheMaximumNumberOfAssessments() {
        model.answerWith(request -> {
            throw new RateLimitException("slow down");
        });
        UUID id = registered(Instant.now(), null, 0);

        assessor.assess(id);
        for (int attempt = 1; attempt < config.maxAssessmentAttempts(); attempt++) {
            assertThat(read(id).status).isEqualTo(ClaimStatus.REGISTERED);
            retryTimeHasCome(id);
            recovery.recover();
        }

        ClaimEntity claim = read(id);
        assertThat(claim.status).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failureStep).isEqualTo("estimate");
        assertThat(claim.assessmentAttempts).isEqualTo(config.maxAssessmentAttempts());
        assertThat(model.requests()).hasSize(config.maxAssessmentAttempts());
    }

    @Test
    void ac3AnswerThatCannotBeMappedFailsAfterOneAssessment() {
        model.answerWith(request -> "not json at all");
        UUID id = registered(Instant.now(), null, 0);

        assessor.assess(id);

        ClaimEntity claim = read(id);
        assertThat(claim.status).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failureStep).isEqualTo("estimate");
        assertThat(claim.assessmentAttempts).isEqualTo(1);
        assertThat(claim.nextAttemptAt).isNull();
    }

    @Test
    void ac4ClaimWaitingForItsNextAttemptIsNotAssessedBeforeThatTime() {
        UUID id = registered(Instant.now().minus(Duration.ofDays(1)), Instant.now().plus(Duration.ofHours(1)), 1);

        recovery.recover();

        assertThat(read(id).status).isEqualTo(ClaimStatus.REGISTERED);
        assertThat(model.requests()).isEmpty();
    }
}
