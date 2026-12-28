package org.acme.claims.customerview;

import org.acme.llm.StubChatModel;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.agentcall.AgentCallException;
import org.acme.claims.policy.PolicyType;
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
    CustomerViewer viewer;

    @Inject
    CustomerViewAgent agent;

    @Inject
    StubChatModel model;

    @BeforeEach
    void resetModel() {
        model.reset();
    }

    @Test
    void ac1EachAssessmentStandsAlone() {
        model.answerWith(() -> FULL);

        agent.assess("claim-1", new CustomerFacts(17, 1, List.of(new PolicyFacts(PolicyType.CAR, PolicyStatus.ACTIVE))));
        agent.assess("claim-1", new CustomerFacts(4, 1, List.of(new PolicyFacts(PolicyType.HOME, PolicyStatus.ACTIVE))));

        assertThat(model.requests()).hasSize(2);
        String second = model.requests().getLast().messages().stream().map(Object::toString)
                .reduce("", String::concat);
        assertThat(second).contains("Tenure: 4 years").doesNotContain("Tenure: 17 years");
    }

    @Test
    void ac2ReturnsTheSecondAnswerAfterAReprompt() {
        AtomicInteger calls = new AtomicInteger();
        model.answerWith(() -> calls.getAndIncrement() == 0 ? NO_SUMMARY : FULL);

        CustomerView view = viewer.describe(UUID.randomUUID(), "C-1001").orElseThrow();

        assertThat(view.summary()).isEqualTo("Long-standing customer with three contracts.");
        assertThat(model.requests()).hasSize(2);
        String reprompt = model.requests().getLast().messages().getLast().toString();
        assertThat(reprompt).contains("These fields are invalid: summary");
    }

    @Test
    void ac3FailsAfterTwoModelCalls() {
        model.answerWith(() -> NO_VALUE_TIER);

        assertThatThrownBy(() -> viewer.describe(UUID.randomUUID(), "C-1001")).isInstanceOf(AgentCallException.class);

        assertThat(model.requests()).hasSize(2);
    }

    @Test
    void ac4CallsTheModelOnceForAFullAnswer() {
        model.answerWith(() -> FULL);

        viewer.describe(UUID.randomUUID(), "C-1001");

        assertThat(model.requests()).hasSize(1);
    }
}
