package org.acme.claims.llm;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.IncidentType;
import org.acme.claims.fraud.FraudCase;
import org.acme.claims.fraud.FraudScorer;
import org.acme.claims.fraud.FraudScoringException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A model server that always answers 500 gets two requests from one agent call: the first one and one retry
 * (ADR 0006, Amendment 2). The profile is the one of {@link StrictJsonSchemaTest}, so the application does not restart.
 */
@QuarkusTest
@TestProfile(StrictJsonSchemaTest.RealModelClient.class)
class ModelRetryTest {

    private static final FraudCase CASE = new FraudCase(IncidentType.HAIL, LocalDate.of(2026, 11, 20),
            new BigDecimal("5100.00"), 21, true, true, 0, 0, false, false);

    @Inject
    FraudScorer scorer;

    private static OpenAiRecorder openAi;

    @BeforeAll
    static void startServer() {
        openAi = new OpenAiRecorder(Integer.getInteger("acme.test.openai-port"));
    }

    @AfterAll
    static void stopServer() {
        openAi.stop();
    }

    @Test
    void ac4AServerThatAnswers500ReceivesTwoRequests() {
        openAi.answerWithStatus(500);

        assertThatThrownBy(() -> scorer.score(UUID.randomUUID(), CASE)).isInstanceOf(FraudScoringException.class);

        assertThat(openAi.bodies()).hasSize(2);
    }
}
