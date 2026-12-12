package org.acme.claims.customerview;

import org.acme.api.claims.RetentionRisk;
import org.acme.api.claims.ValueTier;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.acme.audit.RecordingAuditLog;
import org.acme.promptversion.HashedPromptVersions;
import tools.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

import org.acme.claims.policy.Customer;
import org.acme.claims.policy.Policy;
import org.acme.claims.policy.PolicyService;
import org.acme.claims.policy.PolicyType;
import org.acme.claims.llm.TestLlmConfig;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LlmCustomerViewerTest {

    private static final String MEDICAL_NOTES = "TEST DATA: treated hypertension, non-smoker";

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-09T10:00:00Z"), ZoneOffset.UTC);

    private static final UUID CLAIM = UUID.randomUUID();

    private final List<CustomerFacts> prompts = new ArrayList<>();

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

    private static final CustomerAssessment ASSESSMENT = new CustomerAssessment(ValueTier.HIGH,
            RetentionRisk.MEDIUM, "Long-standing customer with three contracts.");

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();

    @AfterAll
    static void shutdown() {
        EXECUTOR.shutdownNow();
    }

    private CustomerViewer agent(Function<CustomerFacts, CustomerAssessment> answer) {
        return agent(answer, Duration.ofSeconds(5));
    }

    private CustomerViewer agent(Function<CustomerFacts, CustomerAssessment> answer, Duration timeout) {
        CustomerViewAgent aiService = facts -> {
            prompts.add(facts);
            return answer.apply(facts);
        };
        return new LlmCustomerViewer(POLICIES, aiService, CLOCK, TestLlmConfig.of(timeout), EXECUTOR,
                new RecordingAuditLog(), new HashedPromptVersions(), new ObjectMapper());
    }

    @Test
    void describesMarieFromHerPolicies() {
        CustomerView view = agent(facts -> ASSESSMENT).describe(CLAIM, "C-1001").orElseThrow();

        assertThat(view.customerId()).isEqualTo("C-1001");
        assertThat(view.productsHeld()).containsExactlyInAnyOrder(PolicyType.CAR, PolicyType.HOME, PolicyType.LIFE);
        assertThat(view.tenureYears()).isEqualTo(12);
        assertThat(view.valueTier()).isEqualTo(ValueTier.HIGH);
        assertThat(view.retentionRisk()).isEqualTo(RetentionRisk.MEDIUM);
        assertThat(view.summary()).isNotBlank();
    }

    @Test
    void factsHoldOnlyTenureCountAndTypeAndStatusOfEachPolicy() {
        agent(facts -> ASSESSMENT).describe(CLAIM, "C-1001");

        assertThat(prompts).containsExactly(new CustomerFacts(12, 3, List.of(
                new PolicyFacts(PolicyType.CAR, PolicyStatus.ACTIVE),
                new PolicyFacts(PolicyType.HOME, PolicyStatus.ACTIVE),
                new PolicyFacts(PolicyType.LIFE, PolicyStatus.ACTIVE))));
        assertThat(prompts.getFirst().toString()).doesNotContain("hypertension").doesNotContain("LIFE-2016-0008")
                .doesNotContain("987654").doesNotContain("Marie").doesNotContain("Laurent");
    }

    @Test
    void factsListTheStatusOfEachPolicyAtTheClockDate() {
        PolicyService policies = new PolicyService() {
            private final List<Policy> all = List.of(
                    new Policy("P-1", "C-1001", PolicyType.CAR, LocalDate.of(2020, 1, 1), LocalDate.of(2025, 1, 1),
                            java.math.BigDecimal.ONE, java.math.BigDecimal.TEN, List.of(), null),
                    new Policy("P-2", "C-1001", PolicyType.HOME, LocalDate.of(2027, 1, 1), LocalDate.of(2028, 1, 1),
                            java.math.BigDecimal.ONE, java.math.BigDecimal.TEN, List.of(), null));

            @Override
            public Optional<Policy> findPolicy(String policyNumber) {
                return Optional.empty();
            }

            @Override
            public List<Policy> policiesOf(String customerId) {
                return all;
            }

            @Override
            public Optional<Customer> findCustomer(String customerId) {
                return Optional.of(new Customer("C-1001", "Marie", "Laurent", LocalDate.of(2014, 3, 1)));
            }
        };
        CustomerViewAgent capture = facts -> {
            prompts.add(facts);
            return ASSESSMENT;
        };

        new LlmCustomerViewer(policies, capture, CLOCK, TestLlmConfig.of(Duration.ofSeconds(5)), EXECUTOR,
                new RecordingAuditLog(), new HashedPromptVersions(), new ObjectMapper()).describe(CLAIM, "C-1001");

        assertThat(prompts.getFirst().policies()).containsExactly(
                new PolicyFacts(PolicyType.CAR, PolicyStatus.EXPIRED),
                new PolicyFacts(PolicyType.HOME, PolicyStatus.NOT_STARTED));
    }

    @Test
    void returnsEmptyAndDoesNotCallTheModelForAnUnknownCustomer() {
        assertThat(agent(facts -> ASSESSMENT).describe(CLAIM, "C-9999")).isEmpty();
        assertThat(prompts).isEmpty();
    }

    @Test
    void cancelsASlowModelCallAndThrowsCustomerViewException() throws Exception {
        AtomicBoolean interrupted = new AtomicBoolean();
        CountDownLatch done = new CountDownLatch(1);
        CustomerViewer slow = agent(facts -> {
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException e) {
                interrupted.set(true);
            } finally {
                done.countDown();
            }
            return ASSESSMENT;
        }, Duration.ofMillis(100));

        assertThatThrownBy(() -> slow.describe(CLAIM, "C-1001")).isInstanceOf(CustomerViewException.class)
                .hasMessageContaining("did not answer");

        assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(interrupted).isTrue();
    }

    @Test
    void failsWithTheOriginalCauseWhenTheModelCallFails() {
        IllegalStateException failure = new IllegalStateException("boom");
        CustomerViewer failing = agent(facts -> {
            throw failure;
        });

        assertThatThrownBy(() -> failing.describe(CLAIM, "C-1001")).isInstanceOf(CustomerViewException.class)
                .hasCause(failure);
    }

    @Test
    void theOldTypeNamesNoLongerExist() {
        assertThatThrownBy(() -> Class.forName("org.acme.claims.customerview.CustomerViewAiService"))
                .isInstanceOf(ClassNotFoundException.class);
        assertThatThrownBy(() -> Class.forName("org.acme.claims.customerview.LlmCustomerViewAgent"))
                .isInstanceOf(ClassNotFoundException.class);
    }
}
