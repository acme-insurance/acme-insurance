package org.acme.claims.customerview;

import java.util.concurrent.atomic.AtomicInteger;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.claims.llm.StubChatModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class CustomerViewRepromptTest {

    private static final String FULL = """
            {"valueTier":"HIGH","retentionRisk":"MEDIUM","summary":"Long-standing customer with three contracts."}
            """;

    private static final String NO_SUMMARY = "{\"valueTier\":\"HIGH\",\"retentionRisk\":\"MEDIUM\"}";

    private static final String NO_VALUE_TIER = "{\"retentionRisk\":\"MEDIUM\",\"summary\":\"Some summary.\"}";

    @Inject
    CustomerViewAgent agent;

    @Inject
    CustomerViewAiService aiService;

    @Inject
    StubChatModel model;

    @BeforeEach
    void resetModel() {
        model.reset();
    }

    @Test
    void ac1EachAssessmentStandsAlone() {
        model.answerWith(() -> FULL);

        aiService.assess("Tenure: 12 years, FIRST-CUSTOMER-FACTS");
        aiService.assess("Tenure: 3 years, SECOND-CUSTOMER-FACTS");

        assertThat(model.requests()).hasSize(2);
        String second = model.requests().getLast().messages().stream().map(Object::toString)
                .reduce("", String::concat);
        assertThat(second).contains("SECOND-CUSTOMER-FACTS").doesNotContain("FIRST-CUSTOMER-FACTS");
    }

    @Test
    void ac2ReturnsTheSecondAnswerAfterAReprompt() {
        AtomicInteger calls = new AtomicInteger();
        model.answerWith(() -> calls.getAndIncrement() == 0 ? NO_SUMMARY : FULL);

        CustomerView view = agent.describe("C-1001").orElseThrow();

        assertThat(view.summary()).isEqualTo("Long-standing customer with three contracts.");
        assertThat(model.requests()).hasSize(2);
        String second = model.requests().getLast().messages().stream().map(Object::toString)
                .reduce("", String::concat);
        assertThat(second).contains("summary");
    }

    @Test
    void ac3FailsAfterTwoModelCalls() {
        model.answerWith(() -> NO_VALUE_TIER);

        assertThatThrownBy(() -> agent.describe("C-1001")).isInstanceOf(CustomerViewException.class);

        assertThat(model.requests()).hasSize(2);
    }

    @Test
    void ac4CallsTheModelOnceForAFullAnswer() {
        model.answerWith(() -> FULL);

        agent.describe("C-1001");

        assertThat(model.requests()).hasSize(1);
    }
}
