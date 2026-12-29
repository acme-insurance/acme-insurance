package org.acme.claims.assessment;

import org.acme.llm.StubChatModel;
import dev.langchain4j.exception.RateLimitException;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.claims.ClaimAssessor;
import org.acme.claims.ClaimEntity;
import org.acme.claims.StoredAnswer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The answers of finished agent steps are kept between two assessments of a claim, with the stub chat model.
 */
@QuarkusTest
class StoredAnswersTest {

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
    StubChatModel model;

    @Inject
    AuditLog auditLog;

    @Inject
    ObjectMapper mapper;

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

    private static void registeredAgain(UUID id) {
        QuarkusTransaction.requiringNew().run(() -> {
            ClaimEntity claim = ClaimEntity.findById(id);
            assertThat(claim.status).isEqualTo(ClaimStatus.REGISTERED);
            claim.nextAttemptAt = null;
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

    private AtomicBoolean rateLimitFraudOnce() {
        AtomicBoolean pending = new AtomicBoolean(true);
        model.answerWith(request -> {
            String prompt = request.messages().toString();
            if (prompt.contains("score how suspicious") && pending.getAndSet(false)) {
                throw new RateLimitException("slow down");
            }
            return answerFor(prompt);
        });
        return pending;
    }

    @Test
    void ac1EstimateAndDamageAreNotCalledAgainAfterARateLimitAtTheFraudStep() {
        rateLimitFraudOnce();
        UUID id = registered();

        assessor.assess(id);
        assertThat(read(id).status).isEqualTo(ClaimStatus.REGISTERED);
        registeredAgain(id);
        assessor.assess(id);

        ClaimEntity done = read(id);
        assertThat(done.status).isIn(ClaimStatus.AWAITING_ADJUSTER, ClaimStatus.APPROVED);
        assertThat(calls("Extract the data of the garage estimate")).isEqualTo(1);
        assertThat(calls("attached photos")).isEqualTo(1);
        assertThat(calls("score how suspicious")).isEqualTo(2);
        assertThat(done.proposalJson).contains("CARROSSERIE MARTIN").contains("Many small round dents");
    }

    @Test
    void ac2TheAuditLogHasOneSuccessfulEntryPerAgentAfterTheSecondAttempt() {
        rateLimitFraudOnce();
        UUID id = registered();

        assessor.assess(id);
        registeredAgain(id);
        assessor.assess(id);

        List<AuditEntry> calls = auditLog.entriesOf(id.toString()).stream()
                .filter(entry -> entry.action().equals("agent-call")).toList();
        for (String actor : List.of("EstimateAgent", "DamageAgent", "FraudAgent", "CustomerViewAgent")) {
            long successes = calls.stream().filter(entry -> entry.actor().equals(actor))
                    .filter(entry -> mapper.readTree(entry.details()).get("output").isObject()
                            && !mapper.readTree(entry.details()).get("output").has("failed")).count();
            assertThat(successes).as(actor).isEqualTo(1);
        }
    }

    @Test
    void ac3NoAnswerIsLeftWhenTheAssessmentEndsWithAProposal() {
        rateLimitFraudOnce();
        UUID id = registered();

        assessor.assess(id);
        assertThat(stored(id)).isEqualTo(2);
        registeredAgain(id);
        assessor.assess(id);

        assertThat(read(id).proposalJson).isNotNull();
        assertThat(stored(id)).isZero();
    }

    @Test
    void ac3NoAnswerIsLeftWhenTheAssessmentEndsInAFailure() {
        model.answerWith(request -> {
            String prompt = request.messages().toString();
            if (prompt.contains("score how suspicious")) {
                throw new IllegalStateException("broken");
            }
            return answerFor(prompt);
        });
        UUID id = registered();

        assessor.assess(id);

        assertThat(read(id).status).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(stored(id)).isZero();
    }

    @Test
    void ac4AnAnswerThatCannotBeReadIsReplacedByACallOfTheAgent() {
        rateLimitFraudOnce();
        UUID id = registered();

        assessor.assess(id);
        QuarkusTransaction.requiringNew().run(() ->
                StoredAnswer.update("answerJson = ?1 where claimId = ?2 and step = ?3", "{not json", id, "estimate"));
        registeredAgain(id);
        assessor.assess(id);

        assertThat(read(id).proposalJson).isNotNull();
        assertThat(calls("Extract the data of the garage estimate")).isEqualTo(2);
        assertThat(calls("attached photos")).isEqualTo(1);
    }
}
