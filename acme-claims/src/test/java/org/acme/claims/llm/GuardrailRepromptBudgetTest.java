package org.acme.claims.llm;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.FraudLevel;
import org.acme.api.claims.IncidentType;
import org.acme.claims.fraud.FraudAssessment;
import org.acme.claims.fraud.FraudCase;
import org.acme.claims.fraud.FraudScorer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The call budget leaves room for one guardrail reprompt after a first answer.
 */
@QuarkusTest
@TestProfile(GuardrailRepromptBudgetTest.TwoSecondCall.class)
class GuardrailRepromptBudgetTest {

    private static final FraudCase CASE = new FraudCase(IncidentType.HAIL, LocalDate.of(2026, 11, 20),
            new BigDecimal("5100.00"), 21, true, true, 0, 0, false);

    /**
     * Model timeout 1 s, call timeout 2 s.
     */
    public static class TwoSecondCall implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("acme.llm.timeout", "1s", "acme.llm.call-timeout", "2");
        }
    }

    @Inject
    StubChatModel model;

    @Inject
    FraudScorer scorer;

    @AfterEach
    void resetModel() {
        model.reset();
    }

    @Test
    void ac3ARepromptedAnswerArrivesWithinTheCallBudget() {
        AtomicInteger calls = new AtomicInteger();
        model.answerWith(() -> {
            try {
                Thread.sleep(Duration.ofMillis(700));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return calls.incrementAndGet() == 1 ? "not json"
                    : "{\"level\":\"HIGH\",\"signals\":[\"s\"],\"rationale\":\"Second answer.\"}";
        });

        FraudAssessment result = scorer.score(UUID.randomUUID(), CASE);

        assertThat(calls).hasValue(2);
        assertThat(result.level()).isEqualTo(FraudLevel.HIGH);
        assertThat(result.rationale()).isEqualTo("Second answer.");
    }
}
