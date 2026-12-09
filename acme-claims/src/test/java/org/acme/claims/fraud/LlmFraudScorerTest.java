package org.acme.claims.fraud;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.acme.api.claims.IncidentType;
import org.acme.claims.llm.LlmConfig;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LlmFraudScorerTest {

    private static final String SIGNAL = "comprehensive cover added 21 days before the incident";

    private static final String MEDIUM = """
            {"level":"MEDIUM","signals":["comprehensive cover added 21 days before the incident"],
             "rationale":"Recent cover change, everything else is consistent."}
            """;

    private static final FraudCase MARIE = new FraudCase(IncidentType.HAIL, LocalDate.of(2026, 6, 14),
            new BigDecimal("5100.00"), 21, true, true, 0);

    private final List<String> prompts = new ArrayList<>();

    private FraudScorer scorer(Supplier<String> answer) {
        ChatModel model = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                request.messages().forEach(m -> prompts.add(m.toString()));
                return ChatResponse.builder().aiMessage(AiMessage.from(answer.get())).build();
            }
        };
        LlmConfig config = () -> Duration.ofMillis(300);
        return new LlmFraudScorer(model, config);
    }

    @Test
    void returnsTheLevelSignalsAndRationaleOfTheModel() {
        FraudAssessment result = scorer(() -> MEDIUM).score(MARIE);

        assertThat(result.level()).isEqualTo(FraudLevel.MEDIUM);
        assertThat(result.signals()).containsExactly(SIGNAL);
        assertThat(result.rationale()).isNotBlank();
    }

    @Test
    void sendsOnlyTheFraudCaseFieldsToTheModel() {
        scorer(() -> MEDIUM).score(MARIE);

        String prompt = String.join("\n", prompts);
        assertThat(prompt).contains("HAIL", "2026-06-14", "5100.00", "21");
        assertThat(prompt).doesNotContainIgnoringCase("marie")
                .doesNotContainIgnoringCase("address")
                .doesNotContainIgnoringCase("policy number");
    }

    @Test
    void failsWhenTheModelDoesNotAnswerWithinTheTimeout() {
        FraudScorer slow = scorer(() -> {
            try {
                Thread.sleep(5_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return MEDIUM;
        });

        assertThatThrownBy(() -> slow.score(MARIE)).isInstanceOf(FraudScoringException.class);
    }

    @Test
    void failsWhenTheModelAnswersAnUnknownLevel() {
        String unknown = """
                {"level":"CRITICAL","signals":[],"rationale":"x"}
                """;

        assertThatThrownBy(() -> scorer(() -> unknown).score(MARIE)).isInstanceOf(FraudScoringException.class);
    }

    @Test
    void failsWhenTheAnswerIsNotJson() {
        assertThatThrownBy(() -> scorer(() -> "looks fine").score(MARIE)).isInstanceOf(FraudScoringException.class);
    }
}
