package org.acme.claims.customerview;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.acme.claims.llm.LlmConfig;
import org.acme.claims.policy.Customer;
import org.acme.claims.policy.Policy;
import org.acme.claims.policy.PolicyService;
import org.acme.claims.policy.PolicyType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LlmCustomerViewAgentTest {

    private static final String ANSWER = """
            {"valueTier":"HIGH","retentionRisk":"MEDIUM","summary":"Long-standing customer with three contracts."}
            """;

    private static final String MEDICAL_NOTES = "TEST DATA: treated hypertension, non-smoker";

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-09T10:00:00Z"), ZoneOffset.UTC);

    private final List<String> prompts = new ArrayList<>();

    private static Policy policy(String number, PolicyType type, String medicalNotes) {
        return new Policy(number, "C-1001", type, LocalDate.of(2019, 6, 1), LocalDate.of(2027, 5, 31),
                java.math.BigDecimal.valueOf(123), java.math.BigDecimal.valueOf(987654), List.of(), medicalNotes);
    }

    private static final PolicyService POLICIES = new PolicyService() {
        private final Customer marie = new Customer("C-1001", "Marie", "Laurent", LocalDate.of(2014, 3, 1));
        private final List<Policy> policies = List.of(policy("CAR-2024-0042", PolicyType.CAR, null),
                policy("HOME-2019-0117", PolicyType.HOME, null),
                policy("LIFE-2016-0008", PolicyType.LIFE, MEDICAL_NOTES));

        @Override
        public Optional<Policy> findPolicy(String policyNumber) {
            return policies.stream().filter(p -> p.number().equals(policyNumber)).findFirst();
        }

        @Override
        public List<Policy> policiesOf(String customerId) {
            return customerId.equals("C-1001") ? policies : List.of();
        }

        @Override
        public Optional<Customer> findCustomer(String customerId) {
            return customerId.equals("C-1001") ? Optional.of(marie) : Optional.empty();
        }
    };

    private CustomerViewAgent agent(Supplier<String> answer) {
        ChatModel model = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                prompts.add(request.messages().toString());
                return ChatResponse.builder().aiMessage(AiMessage.from(answer.get())).build();
            }
        };
        LlmConfig config = () -> Duration.ofMillis(300);
        return new LlmCustomerViewAgent(POLICIES, model, config, CLOCK);
    }

    @Test
    void describesMarieFromHerPolicies() {
        CustomerView view = agent(() -> ANSWER).describe("C-1001").orElseThrow();

        assertThat(view.customerId()).isEqualTo("C-1001");
        assertThat(view.productsHeld()).containsExactlyInAnyOrder(PolicyType.CAR, PolicyType.HOME, PolicyType.LIFE);
        assertThat(view.tenureYears()).isEqualTo(12);
        assertThat(view.valueTier()).isEqualTo(ValueTier.HIGH);
        assertThat(view.retentionRisk()).isEqualTo(RetentionRisk.MEDIUM);
        assertThat(view.summary()).isNotBlank();
    }

    @Test
    void promptHoldsNoMedicalNotesNorOtherPolicyFieldsOfTheLifePolicy() {
        agent(() -> ANSWER).describe("C-1001");

        assertThat(prompts).hasSize(1);
        String prompt = prompts.getFirst();
        assertThat(prompt).contains("LIFE").doesNotContain(MEDICAL_NOTES).doesNotContain("hypertension")
                .doesNotContain("LIFE-2016-0008").doesNotContain("987654").doesNotContain("123")
                .doesNotContain("Marie").doesNotContain("Laurent").doesNotContain("2016-09");
    }

    @Test
    void returnsEmptyAndDoesNotCallTheModelForAnUnknownCustomer() {
        assertThat(agent(() -> ANSWER).describe("C-9999")).isEmpty();
        assertThat(prompts).isEmpty();
    }

    @Test
    void failsWhenTheModelDoesNotAnswerWithinTheTimeout() {
        CustomerViewAgent slow = agent(() -> {
            try {
                Thread.sleep(5_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return ANSWER;
        });

        assertThatThrownBy(() -> slow.describe("C-1001")).isInstanceOf(CustomerViewException.class);
    }

    @Test
    void failsWhenTheAnswerCannotBeMapped() {
        assertThatThrownBy(() -> agent(() -> "no idea").describe("C-1001"))
                .isInstanceOf(CustomerViewException.class);
        assertThatThrownBy(() -> agent(() -> "{\"valueTier\":\"GOLD\",\"retentionRisk\":\"LOW\",\"summary\":\"x\"}")
                .describe("C-1001")).isInstanceOf(CustomerViewException.class);
    }
}
