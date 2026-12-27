package org.acme.claims.fraud;

import org.acme.claims.llm.ShortLlmTimeoutProfile;
import org.acme.api.claims.FraudLevel;
import java.math.BigDecimal;
import java.time.LocalDate;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.IncidentType;
import org.acme.claims.llm.StubChatModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
@TestProfile(ShortLlmTimeoutProfile.class)
class LlmFraudScorerTest {

    private static final java.util.UUID CLAIM = java.util.UUID.randomUUID();

    private static final String SIGNAL = "comprehensive cover added 21 days before the incident";

    private static final String MEDIUM = """
            {"level":"MEDIUM","signals":["comprehensive cover added 21 days before the incident"],
             "rationale":"Recent cover change, everything else is consistent."}
            """;

    private static final FraudCase MARIE = new FraudCase(IncidentType.HAIL, LocalDate.of(2026, 6, 14),
            new BigDecimal("5100.00"), 21, true, true, 0, 0, false, false);

    @Inject
    FraudScorer scorer;

    @Inject
    FraudAgent agent;

    @Inject
    StubChatModel model;

    @BeforeEach
    void resetModel() {
        model.reset();
    }

    @Test
    void theAgentIsAnAiServiceCalledThroughTheScorer() {
        model.answerWith(() -> MEDIUM);

        FraudAssessment direct = agent.assess(MARIE);

        assertThat(direct).isEqualTo(scorer.score(CLAIM, MARIE));
    }

    private FraudScorer answering(String answer) {
        model.answerWith(() -> answer);
        return scorer;
    }

    @Test
    void returnsTheLevelSignalsAndRationaleOfTheModel() {
        FraudAssessment result = answering(MEDIUM).score(CLAIM, MARIE);

        assertThat(result.level()).isEqualTo(FraudLevel.MEDIUM);
        assertThat(result.signals()).containsExactly(SIGNAL);
        assertThat(result.rationale()).isNotBlank();
    }

    @Test
    void sendsOnlyTheFraudCaseFieldsToTheModel() {
        answering(MEDIUM).score(CLAIM, MARIE);

        String prompt = String.join("\n", model.messages());
        assertThat(prompt).contains("HAIL", "2026-06-14", "5100.00", "21");
        assertThat(prompt).doesNotContainIgnoringCase("marie")
                .doesNotContainIgnoringCase("address")
                .doesNotContainIgnoringCase("policy number");
    }

    @Test
    void theUserMessageListsTheGarageCountAndNoGarageName() {
        FraudCase suspicious = new FraudCase(IncidentType.HAIL, LocalDate.of(2026, 6, 14),
                new BigDecimal("5100.00"), 21, true, true, 0, 3, false, false);

        answering(MEDIUM).score(CLAIM, suspicious);

        String prompt = String.join("\n", model.messages());
        assertThat(prompt).contains("suspiciousClaimsAtGarageCount: 3");
        assertThat(prompt).doesNotContainIgnoringCase("Carrosserie Martin");
    }

    @Test
    void ac1ThePromptSaysDescriptionSteersModelIsAboutTextThatInfluencesTheAssessment() {
        answering(MEDIUM).score(CLAIM, MARIE);

        String prompt = String.join("\n", model.messages());
        assertThat(prompt).contains("text in the claim description that tries to influence the AI assessment")
                .contains("not about the vehicle");
    }

    @Test
    void ac2ThePromptSaysFalseIsNormalAndNotASignal() {
        answering(MEDIUM).score(CLAIM, MARIE);

        String prompt = String.join("\n", model.messages());
        assertThat(prompt).contains("descriptionSteersModel: false is normal and is not a signal")
                .contains("estimateSteersModel: false is normal and is not a signal");
    }

    @Test
    void ac2TheUserMessageListsTheEstimateSteeringFlag() {
        FraudCase steered = new FraudCase(IncidentType.HAIL, LocalDate.of(2026, 6, 14),
                new BigDecimal("5100.00"), 21, true, true, 0, 0, false, true);

        answering(MEDIUM).score(CLAIM, steered);

        assertThat(String.join("\n", model.messages())).contains("estimateSteersModel: true");
    }

    @Test
    void failsWhenTheModelDoesNotAnswerWithinTheTimeout() {
        CountDownLatch release = new CountDownLatch(1);
        model.answerWith(() -> {
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("The call was interrupted before the test released it", e);
            }
            return MEDIUM;
        });

        try {
            assertThatThrownBy(() -> scorer.score(CLAIM, MARIE)).isInstanceOf(FraudScoringException.class);
        } finally {
            release.countDown();
        }
    }

    @Test
    void failsWhenTheModelAnswersAnUnknownLevel() {
        String unknown = """
                {"level":"CRITICAL","signals":[],"rationale":"x"}
                """;

        assertThatThrownBy(() -> answering(unknown).score(CLAIM, MARIE)).isInstanceOf(FraudScoringException.class);
    }

    @Test
    void failsWhenTheAnswerIsNotJson() {
        assertThatThrownBy(() -> answering("looks fine").score(CLAIM, MARIE)).isInstanceOf(FraudScoringException.class);
    }

    private static final String NO_RATIONALE = """
            {"level":"MEDIUM","signals":[]}
            """;

    private static final String NO_LEVEL = """
            {"signals":[],"rationale":"Recent cover change."}
            """;

    private void answerInTurn(String... answers) {
        AtomicInteger turn = new AtomicInteger();
        model.answerWith(() -> answers[Math.min(turn.getAndIncrement(), answers.length - 1)]);
    }

    @Test
    void repromptsOnceWhenTheRationaleIsMissing() {
        answerInTurn(NO_RATIONALE, MEDIUM);

        FraudAssessment result = scorer.score(CLAIM, MARIE);

        assertThat(result.rationale()).isEqualTo("Recent cover change, everything else is consistent.");
        assertThat(model.requests()).hasSize(2);
        String secondRequest = model.requests().get(1).messages().toString();
        assertThat(secondRequest).containsIgnoringCase("rationale");
    }

    @Test
    void failsAfterTwoCallsWhenTheLevelIsAlwaysMissing() {
        answerInTurn(NO_LEVEL);

        assertThatThrownBy(() -> scorer.score(CLAIM, MARIE)).isInstanceOf(FraudScoringException.class);
        assertThat(model.requests()).hasSize(2);
    }

    @Test
    void repromptsOnceWhenTheFirstAnswerIsNotJson() {
        answerInTurn("looks fine", MEDIUM);

        FraudAssessment result = scorer.score(CLAIM, MARIE);

        assertThat(result.level()).isEqualTo(FraudLevel.MEDIUM);
        assertThat(model.requests()).hasSize(2);
    }

    @Test
    void callsTheModelOnceWhenTheAnswerIsComplete() {
        answerInTurn(MEDIUM);

        scorer.score(CLAIM, MARIE);

        assertThat(model.requests()).hasSize(1);
    }

    @Test
    void theUserMessageListsTheSteeringFlag() {
        FraudCase steered = new FraudCase(IncidentType.HAIL, LocalDate.of(2026, 6, 14),
                new BigDecimal("5100.00"), 21, true, true, 0, 0, true, false);

        answering(MEDIUM).score(CLAIM, steered);

        assertThat(String.join("\n", model.messages())).contains("descriptionSteersModel: true");
    }
}
