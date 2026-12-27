package org.acme.claims.llm;

import org.acme.llm.StubChatModel;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import io.quarkus.test.junit.QuarkusTest;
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
@TestProfile(ShortLlmTimeoutProfile.class)
class GuardrailRepromptBudgetTest {

    private static final FraudCase CASE = new FraudCase(IncidentType.HAIL, LocalDate.of(2026, 11, 20),
            new BigDecimal("5100.00"), 21, true, true, 0, 0, false, false);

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
            return calls.incrementAndGet() == 1 ? "not json"
                    : "{\"level\":\"HIGH\",\"signals\":[\"s\"],\"rationale\":\"Second answer.\"}";
        });

        FraudAssessment result = scorer.score(UUID.randomUUID(), CASE);

        assertThat(calls).hasValue(2);
        assertThat(result.level()).isEqualTo(FraudLevel.HIGH);
        assertThat(result.rationale()).isEqualTo("Second answer.");
    }
}
