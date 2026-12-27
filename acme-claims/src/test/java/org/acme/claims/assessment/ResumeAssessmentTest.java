package org.acme.claims.assessment;

import dev.langchain4j.exception.RateLimitException;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.AssessmentRetryConfig;
import org.acme.claims.ClaimEntity;
import org.acme.claims.StoredAnswer;
import org.acme.claims.StuckAssessmentConfig;
import org.acme.claims.StuckAssessmentRecovery;
import org.acme.claims.llm.StubChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A claim left in {@code ASSESSING} past the timeout goes on from the first step without a stored answer, with the
 * stub chat model.
 */
@QuarkusTest
class ResumeAssessmentTest {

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
    StuckAssessmentRecovery recovery;

    @Inject
    StuckAssessmentConfig config;

    @Inject
    AssessmentRetryConfig retry;

    @Inject
    org.acme.claims.ClaimAssessor assessor;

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

    private static long stored(UUID id) {
        return QuarkusTransaction.requiringNew().call(() -> StoredAnswer.countOf(id));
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

    private long calls(String marker) {
        return model.messages().stream().filter(message -> message.contains(marker)).count();
    }

    /**
     * Assesses a claim whose fraud call fails once, then puts it back as Claims leaves it when it stops: {@code ASSESSING}
     * since longer than the timeout, with the answers of the estimate and damage steps stored.
     */
    private UUID interruptedAtFraud(int attempts) {
        AtomicBoolean pending = new AtomicBoolean(true);
        model.answerWith(request -> {
            String prompt = request.messages().toString();
            if (prompt.contains("score how suspicious") && pending.getAndSet(false)) {
                throw new RateLimitException("slow down");
            }
            return answerFor(prompt);
        });
        UUID id = registered();
        assessor.assess(id);
        assertThat(stored(id)).isEqualTo(2);
        QuarkusTransaction.requiringNew().run(() -> {
            ClaimEntity claim = ClaimEntity.findById(id);
            claim.status = ClaimStatus.ASSESSING;
            claim.nextAttemptAt = null;
            claim.assessingSince = Instant.now().minus(config.assessmentTimeout()).minusSeconds(60);
            claim.assessmentAttempts = attempts;
        });
        return id;
    }

    @Test
    void ac1AClaimInterruptedAtTheFraudStepIsAssessedAndOnlyFraudAndCustomerAreCalled() {
        UUID id = interruptedAtFraud(1);

        recovery.recover();

        ClaimEntity done = read(id);
        assertThat(done.status).isIn(ClaimStatus.AWAITING_ADJUSTER, ClaimStatus.APPROVED);
        assertThat(calls("Extract the data of the garage estimate")).isEqualTo(1);
        assertThat(calls("attached photos")).isEqualTo(1);
        assertThat(calls("score how suspicious")).isEqualTo(2);
        assertThat(calls("what a customer is worth")).isEqualTo(1);
        assertThat(done.proposalJson).contains("Many small round dents");
    }

    @Test
    void ac2AClaimWithNoAttemptLeftEndsFailed() {
        UUID id = interruptedAtFraud(retry.maxAssessmentAttempts());

        recovery.recover();

        ClaimEntity claim = read(id);
        assertThat(claim.status).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.failureReason).isEqualTo("The assessment did not finish");
        assertThat(calls("score how suspicious")).isEqualTo(1);
        assertThat(stored(id)).isZero();
    }

    @Test
    void ac3AClaimAssessingForLessThanTheTimeoutIsLeftAlone() {
        UUID id = interruptedAtFraud(1);
        QuarkusTransaction.requiringNew().run(() ->
                ((ClaimEntity) ClaimEntity.findById(id)).assessingSince = Instant.now().minus(Duration.ofSeconds(5)));

        recovery.recover();

        assertThat(read(id).status).isEqualTo(ClaimStatus.ASSESSING);
        assertThat(calls("score how suspicious")).isEqualTo(1);
        assertThat(stored(id)).isEqualTo(2);
    }

    @Test
    void ac4TwoRecoveriesAtTheSameTimeAssessTheClaimOnce() throws Exception {
        UUID id = interruptedAtFraud(1);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Callable<Void> run = () -> {
                recovery.recover();
                return null;
            };
            for (var result : executor.invokeAll(List.of(run, run))) {
                result.get();
            }
        } finally {
            executor.shutdown();
        }

        ClaimEntity done = read(id);
        assertThat(done.status).isIn(ClaimStatus.AWAITING_ADJUSTER, ClaimStatus.APPROVED);
        assertThat(done.assessmentAttempts).isEqualTo(2);
        assertThat(calls("score how suspicious")).isEqualTo(2);
        assertThat(calls("what a customer is worth")).isEqualTo(1);
    }
}
