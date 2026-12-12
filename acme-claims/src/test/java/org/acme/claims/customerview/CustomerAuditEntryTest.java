package org.acme.claims.customerview;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.acme.api.claims.RetentionRisk;
import org.acme.api.claims.ValueTier;
import org.acme.audit.AuditEntry;
import org.acme.audit.RecordingAuditLog;
import org.acme.claims.AssessmentSteps;
import org.acme.claims.llm.TestLlmConfig;
import org.acme.claims.policy.Customer;
import org.acme.claims.policy.Policy;
import org.acme.claims.policy.PolicyService;
import org.acme.claims.policy.PolicyType;
import org.acme.promptversion.HashedPromptVersions;
import org.acme.promptversion.PromptVersions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CustomerAuditEntryTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-09T10:00:00Z"), ZoneOffset.UTC);

    private static final CustomerAssessment ANSWER = new CustomerAssessment(ValueTier.HIGH, RetentionRisk.MEDIUM,
            "Long-standing customer with one contract.");

    private static final PolicyService POLICIES = new PolicyService() {
        private final List<Policy> policies = List.of(new Policy("CAR-1", "C-1001", PolicyType.CAR,
                LocalDate.of(2019, 6, 1), LocalDate.of(2027, 5, 31), java.math.BigDecimal.ONE,
                java.math.BigDecimal.TEN, List.of(), null));

        @Override
        public Optional<Policy> findPolicy(String policyNumber) {
            return Optional.empty();
        }

        @Override
        public List<Policy> policiesOf(String customerId) {
            return policies;
        }

        @Override
        public Optional<Customer> findCustomer(String customerId) {
            return Optional.of(new Customer("C-1001", "Marie", "Laurent", LocalDate.of(2014, 3, 1)));
        }
    };

    private final ObjectMapper mapper = new ObjectMapper();
    private final PromptVersions versions = new HashedPromptVersions();
    private final RecordingAuditLog auditLog = new RecordingAuditLog();
    private final UUID claim = UUID.randomUUID();
    private final List<CustomerFacts> sent = new ArrayList<>();
    private ExecutorService executor;

    @BeforeEach
    void startExecutor() {
        executor = Executors.newCachedThreadPool();
    }

    @AfterEach
    void stopExecutor() {
        executor.shutdownNow();
    }

    private CustomerViewer viewer(CustomerViewAgent agent) {
        CustomerViewAgent recording = facts -> {
            sent.add(facts);
            return agent.assess(facts);
        };
        return new LlmCustomerViewer(POLICIES, recording, CLOCK, TestLlmConfig.of(Duration.ofSeconds(5)), executor,
                auditLog, versions, mapper);
    }

    private JsonNode onlyDetails() {
        List<AuditEntry> entries = auditLog.entriesOf(claim.toString());
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().actor()).isEqualTo("CustomerViewAgent");
        assertThat(entries.getFirst().action()).isEqualTo("agent-call");
        return mapper.readTree(entries.getFirst().details());
    }

    @Test
    void aSuccessfulCallRecordsModelPromptVersionInputOutputAndDuration() {
        CustomerView view = viewer(facts -> ANSWER).describe(claim, "C-1001").orElseThrow();

        JsonNode details = onlyDetails();
        assertThat(details.get("model").asString()).isEqualTo("test-model");
        assertThat(details.get("promptVersion").asString()).isEqualTo(versions.of(CustomerViewAgent.class));
        assertThat(details.get("input")).isEqualTo(mapper.readTree(mapper.writeValueAsString(sent.getFirst())));
        assertThat(details.get("output")).isEqualTo(mapper.readTree(mapper.writeValueAsString(
                AssessmentSteps.toStep(view))));
        assertThat(details.get("durationMs").asLong()).isBetween(0L, 5_000L);
    }

    @Test
    void aFailedCallRecordsTheFixedReasonAndNotTheExceptionMessage() {
        CustomerViewer viewer = viewer(facts -> {
            throw new IllegalStateException("secret-model-message");
        });

        assertThatThrownBy(() -> viewer.describe(claim, "C-1001")).isInstanceOf(CustomerViewException.class);

        assertThat(onlyDetails().get("output")).isEqualTo(mapper.valueToTree(AssessmentSteps.reason("customer")));
        assertThat(auditLog.entriesOf(claim.toString()).getFirst().details()).doesNotContain("secret-model-message");
    }

    @Test
    void anAuditWriteFailureFailsTheCustomerView() {
        auditLog.failOnWrite();

        assertThatThrownBy(() -> viewer(facts -> ANSWER).describe(claim, "C-1001"))
                .isInstanceOf(CustomerViewException.class);
    }

    @Test
    void anUnknownCustomerWritesNoEntry() {
        PolicyService none = new PolicyService() {
            @Override
            public Optional<Policy> findPolicy(String policyNumber) {
                return Optional.empty();
            }

            @Override
            public List<Policy> policiesOf(String customerId) {
                return List.of();
            }

            @Override
            public Optional<Customer> findCustomer(String customerId) {
                return Optional.empty();
            }
        };
        CustomerViewer viewer = new LlmCustomerViewer(none, facts -> ANSWER, CLOCK,
                TestLlmConfig.of(Duration.ofSeconds(5)), executor, auditLog, versions, mapper);

        assertThat(viewer.describe(claim, "C-9999")).isEmpty();
        assertThat(auditLog.entriesOf(claim.toString())).isEmpty();
    }
}
