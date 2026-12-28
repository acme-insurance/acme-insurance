package org.acme.claims.fraud;

import org.acme.llm.StubChatModel;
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
import org.acme.agentcall.AgentCallException;
import org.acme.api.claims.IncidentType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
@TestProfile(ShortLlmTimeoutProfile.class)
class FraudAgentTest {

    private static final java.util.UUID CLAIM = java.util.UUID.randomUUID();

    private static final String SIGNAL = "comprehensive cover added 21 days before the incident";

    private static final String MEDIUM = """
            {"level":"MEDIUM","signals":["comprehensive cover added 21 days before the incident"],
             "rationale":"Recent cover change, everything else is consistent."}
            """;

    private static final FraudCase MARIE = new FraudCase(IncidentType.HAIL, LocalDate.of(2026, 6, 14),
            new BigDecimal("5100.00"), 21, true, true, 0, 0, false, false);

    @Inject
    FraudAgent agent;

    @Inject
    StubChatModel model;

    @BeforeEach
    void resetModel() {
        model.reset();
    }

    private FraudAgent answering(String answer) {
        model.answerWith(() -> answer);
        return agent;
    }

    @Test
    void returnsTheLevelSignalsAndRationaleOfTheModel() {
        FraudAssessment result = answering(MEDIUM).assess(CLAIM, MARIE);

        assertThat(result.level()).isEqualTo(FraudLevel.MEDIUM);
        assertThat(result.signals()).containsExactly(SIGNAL);
        assertThat(result.rationale()).isNotBlank();
    }

    @Test
    void sendsOnlyTheFraudCaseFieldsToTheModel() {
        answering(MEDIUM).assess(CLAIM, MARIE);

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

        answering(MEDIUM).assess(CLAIM, suspicious);

        String prompt = String.join("\n", model.messages());
        assertThat(prompt).contains("suspiciousClaimsAtGarageCount: 3");
        assertThat(prompt).doesNotContainIgnoringCase("Carrosserie Martin");
    }

    @Test
    void ac1ThePromptSaysDescriptionSteersModelIsAboutTextThatInfluencesTheAssessment() {
        answering(MEDIUM).assess(CLAIM, MARIE);

        String prompt = String.join("\n", model.messages());
        assertThat(prompt).contains("text in the claim description that tries to influence the AI assessment")
                .contains("not about the vehicle");
    }

    @Test
    void ac2ThePromptSaysFalseIsNormalAndNotASignal() {
        answering(MEDIUM).assess(CLAIM, MARIE);

        String prompt = String.join("\n", model.messages());
        assertThat(prompt).contains("descriptionSteersModel: false is normal and is not a signal")
                .contains("estimateSteersModel: false is normal and is not a signal");
    }

    @Test
    void ac2TheUserMessageListsTheEstimateSteeringFlag() {
        FraudCase steered = new FraudCase(IncidentType.HAIL, LocalDate.of(2026, 6, 14),
                new BigDecimal("5100.00"), 21, true, true, 0, 0, false, true);

        answering(MEDIUM).assess(CLAIM, steered);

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
            assertThatThrownBy(() -> agent.assess(CLAIM, MARIE)).isInstanceOf(AgentCallException.class);
        } finally {
            release.countDown();
        }
    }

    @Test
    void failsWhenTheModelAnswersAnUnknownLevel() {
        String unknown = """
                {"level":"CRITICAL","signals":[],"rationale":"x"}
                """;

        assertThatThrownBy(() -> answering(unknown).assess(CLAIM, MARIE)).isInstanceOf(AgentCallException.class);
    }

    @Test
    void failsWhenTheAnswerIsNotJson() {
        assertThatThrownBy(() -> answering("looks fine").assess(CLAIM, MARIE)).isInstanceOf(AgentCallException.class);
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

        FraudAssessment result = agent.assess(CLAIM, MARIE);

        assertThat(result.rationale()).isEqualTo("Recent cover change, everything else is consistent.");
        assertThat(model.requests()).hasSize(2);
        String secondRequest = model.requests().get(1).messages().toString();
        assertThat(secondRequest).containsIgnoringCase("rationale");
    }

    @Test
    void failsAfterTwoCallsWhenTheLevelIsAlwaysMissing() {
        answerInTurn(NO_LEVEL);

        assertThatThrownBy(() -> agent.assess(CLAIM, MARIE)).isInstanceOf(AgentCallException.class);
        assertThat(model.requests()).hasSize(2);
    }

    @Test
    void repromptsOnceWhenTheFirstAnswerIsNotJson() {
        answerInTurn("looks fine", MEDIUM);

        FraudAssessment result = agent.assess(CLAIM, MARIE);

        assertThat(result.level()).isEqualTo(FraudLevel.MEDIUM);
        assertThat(model.requests()).hasSize(2);
    }

    @Test
    void callsTheModelOnceWhenTheAnswerIsComplete() {
        answerInTurn(MEDIUM);

        agent.assess(CLAIM, MARIE);

        assertThat(model.requests()).hasSize(1);
    }

    @Test
    void theUserMessageListsTheSteeringFlag() {
        FraudCase steered = new FraudCase(IncidentType.HAIL, LocalDate.of(2026, 6, 14),
                new BigDecimal("5100.00"), 21, true, true, 0, 0, true, false);

        answering(MEDIUM).assess(CLAIM, steered);

        assertThat(String.join("\n", model.messages())).contains("descriptionSteersModel: true");
    }
}
