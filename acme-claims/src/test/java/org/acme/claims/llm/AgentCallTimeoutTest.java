package org.acme.claims.llm;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.IncidentType;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.claims.AssessmentSteps;
import org.acme.claims.customerview.CustomerViewException;
import org.acme.claims.customerview.CustomerViewer;
import org.acme.claims.damage.DamageAssessmentException;
import org.acme.claims.damage.DamageAssessor;
import org.acme.claims.documents.Document;
import org.acme.claims.estimate.EstimateExtractionException;
import org.acme.claims.estimate.EstimateExtractor;
import org.acme.claims.fraud.FraudCase;
import org.acme.claims.fraud.FraudScorer;
import org.acme.claims.fraud.FraudScoringException;
import org.acme.claims.policy.Policy;
import org.acme.claims.policy.PolicyService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A model slower than {@code acme.llm.call-timeout} ends each of the four agent calls with the agent's own exception.
 */
@QuarkusTest
@TestProfile(AgentCallTimeoutTest.OneSecondCall.class)
class AgentCallTimeoutTest {

    private static final Duration LIMIT = Duration.ofSeconds(3);

    private static final String ESTIMATE = "CARROSSERIE MARTIN - Lyon\nTOTAL: 100.00 EUR";

    private static final String DESCRIPTION = "Hail damaged the roof, the hood and the windscreen";

    private static final FraudCase CASE = new FraudCase(IncidentType.HAIL, LocalDate.of(2026, 11, 20),
            new BigDecimal("5100.00"), 21, true, true, 0, 0, false);

    /**
     * Model timeout 500 ms, call timeout 1 s.
     */
    public static class OneSecondCall implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("acme.llm.timeout", "500ms", "acme.llm.call-timeout", "1");
        }
    }

    @Inject
    StubChatModel model;

    @Inject
    AuditLog auditLog;

    @Inject
    PolicyService policies;

    @Inject
    FraudScorer scorer;

    @Inject
    EstimateExtractor extractor;

    @Inject
    DamageAssessor assessor;

    @Inject
    CustomerViewer viewer;

    private final UUID claim = UUID.randomUUID();

    private final CountDownLatch release = new CountDownLatch(1);

    @BeforeEach
    void slowModel() {
        model.reset();
        model.answerWith(() -> {
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("The call was interrupted before the test released it", e);
            }
            return StubChatModel.ANSWER;
        });
    }

    @AfterEach
    void resetModel() {
        release.countDown();
        model.reset();
    }

    private static List<Document> photos() {
        return List.of(new Document("DOC-IMG-1", "image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, 1}));
    }

    private static void within(Runnable call) {
        long start = System.nanoTime();
        call.run();
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(LIMIT);
    }

    @Test
    void ac1EachAgentCallEndsWithItsOwnExceptionWithinThreeSeconds() {
        within(() -> assertThatThrownBy(() -> scorer.score(claim, CASE)).isInstanceOf(FraudScoringException.class));
        within(() -> assertThatThrownBy(() -> extractor.extract(claim, ESTIMATE))
                .isInstanceOf(EstimateExtractionException.class));
        within(() -> assertThatThrownBy(() -> assessor.assess(claim, DESCRIPTION, photos()))
                .isInstanceOf(DamageAssessmentException.class));
        within(() -> assertThatThrownBy(() -> viewer.describe(claim, "C-1001"))
                .isInstanceOf(CustomerViewException.class));
    }

    @Test
    void ac2EachTimeoutIsAuditedWithItsReasonAndNoMedicalData() {
        assertThatThrownBy(() -> scorer.score(claim, CASE)).isInstanceOf(FraudScoringException.class);
        assertThatThrownBy(() -> extractor.extract(claim, ESTIMATE)).isInstanceOf(EstimateExtractionException.class);
        assertThatThrownBy(() -> assessor.assess(claim, DESCRIPTION, photos()))
                .isInstanceOf(DamageAssessmentException.class);
        assertThatThrownBy(() -> viewer.describe(claim, "C-1001")).isInstanceOf(CustomerViewException.class);

        Map<String, String> reasons = Map.of("FraudAgent", AssessmentSteps.reason(AssessmentSteps.FRAUD),
                "EstimateAgent", AssessmentSteps.reason(AssessmentSteps.ESTIMATE),
                "DamageAgent", AssessmentSteps.reason(AssessmentSteps.DAMAGE),
                "CustomerViewAgent", AssessmentSteps.reason(AssessmentSteps.CUSTOMER));
        List<AuditEntry> entries = auditLog.entriesOf(claim.toString());
        reasons.forEach((actor, reason) -> {
            List<AuditEntry> own = entries.stream().filter(e -> e.actor().equals(actor)).toList();
            assertThat(own).as(actor).hasSize(1);
            assertThat(own.getFirst().action()).isEqualTo("agent-call");
            assertThat(own.getFirst().details()).contains(reason);
        });
        List<String> notes = policies.policiesOf("C-1001").stream().map(Policy::medicalNotes)
                .filter(n -> n != null && !n.isBlank()).toList();
        assertThat(notes).isNotEmpty();
        for (AuditEntry entry : entries) {
            assertThat(entry.details()).doesNotContain("medicalNotes");
            notes.forEach(note -> assertThat(entry.details()).doesNotContain(note));
        }
    }

    @Test
    void ac5ACallMadeFromAVirtualThreadReachesTheModelOnThatThread() throws Exception {
        AtomicReference<Thread> seen = new AtomicReference<>();
        model.answerWith(() -> {
            seen.set(Thread.currentThread());
            return "{\"level\":\"LOW\",\"signals\":[],\"rationale\":\"Nothing unusual.\"}";
        });
        AtomicReference<Thread> caller = new AtomicReference<>();

        Thread.ofVirtual().start(() -> {
            caller.set(Thread.currentThread());
            scorer.score(claim, CASE);
        }).join();

        assertThat(seen.get()).isNotNull().isSameAs(caller.get());
        assertThat(seen.get().isVirtual()).isTrue();
    }
}
