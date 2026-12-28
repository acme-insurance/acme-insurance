package org.acme.claims.customerview;

import org.acme.llm.StubChatModel;
import java.util.List;
import java.util.Arrays;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.claims.policy.PolicyType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class CustomerViewAgentTest {

    private static final String ANSWER = """
            {"valueTier":"HIGH","retentionRisk":"MEDIUM","summary":"Long-standing customer."}
            """;

    @Inject
    CustomerViewAgent agent;

    @Inject
    StubChatModel model;

    @BeforeEach
    void resetModel() {
        model.reset();
        model.answerWith(() -> ANSWER);
    }

    @Test
    void theInputIsARecordOfTenureCountAndPolicyFactsOnly() {
        assertThat(CustomerFacts.class.isRecord()).isTrue();
        assertThat(Arrays.stream(CustomerFacts.class.getRecordComponents()).map(c -> c.getName()))
                .containsExactly("tenureYears", "policyCount", "policies");
        assertThat(Arrays.stream(PolicyFacts.class.getRecordComponents()).map(c -> c.getName()))
                .containsExactly("productType", "status");
        assertThat(PolicyStatus.values()).extracting(Enum::name).containsExactly("ACTIVE", "EXPIRED", "NOT_STARTED");
    }

    @Test
    void theModelReceivesTheSameFactsAsBefore() {
        agent.assess("claim-1", new CustomerFacts(12, 2, List.of(new PolicyFacts(PolicyType.CAR, PolicyStatus.ACTIVE),
                new PolicyFacts(PolicyType.LIFE, PolicyStatus.EXPIRED))));

        String prompt = String.join("\n", model.messages());
        assertThat(prompt).contains("Customer facts:\nTenure: 12 years\nNumber of policies: 2\n")
                .contains("- CAR, ACTIVE").contains("- LIFE, EXPIRED");
    }
}
