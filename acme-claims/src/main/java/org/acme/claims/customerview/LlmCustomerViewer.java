package org.acme.claims.customerview;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.acme.audit.AuditLog;
import org.acme.claims.AssessmentSteps;
import org.acme.claims.llm.LlmConfig;
import org.acme.claims.llm.TokenUsageDetails;
import org.acme.claims.llm.TokenUsageScope;
import org.acme.claims.policy.Customer;
import org.acme.claims.policy.Policy;
import org.acme.claims.policy.PolicyService;
import org.acme.claims.policy.PolicyType;
import org.acme.promptversion.PromptVersions;
import tools.jackson.databind.ObjectMapper;

/**
 * {@link CustomerViewer} backed by the {@link CustomerViewAgent}. Code derives the products and the tenure; the
 * model answers the value tier, the retention risk and the summary. The prompt holds only the product type and status
 * of each policy, the tenure and the number of policies: no medical data, no names, no identifiers.
 */
@ApplicationScoped
public class LlmCustomerViewer implements CustomerViewer {

    private static final String ACTOR = "CustomerViewAgent";
    private static final String ACTION = "agent-call";

    private record Details(String model, String promptVersion, CustomerFacts input, Object output, long durationMs,
            TokenUsageDetails tokenUsage) {
    }

    private final PolicyService policyService;
    private final CustomerViewAgent agent;
    private final Clock clock;
    private final LlmConfig config;
    private final AuditLog auditLog;
    private final PromptVersions promptVersions;
    private final ObjectMapper mapper;

    /**
     * Creates the viewer.
     *
     * @param policyService source of the customer and policy data
     * @param agent         the AI Service that calls the model
     * @param clock         the clock used to compute the tenure
     * @param config        LLM configuration, for the model name
     * @param auditLog      where the call is recorded
     * @param promptVersions computes the prompt version of the agent
     * @param mapper        writes the details of the audit entry
     */
    @Inject
    public LlmCustomerViewer(PolicyService policyService, CustomerViewAgent agent, Clock clock,
            LlmConfig config, AuditLog auditLog, PromptVersions promptVersions, ObjectMapper mapper) {
        this.policyService = policyService;
        this.agent = agent;
        this.clock = clock;
        this.config = config;
        this.auditLog = auditLog;
        this.promptVersions = promptVersions;
        this.mapper = mapper;
    }

    @Override
    public Optional<CustomerView> describe(UUID claimId, String customerId) {
        Optional<Customer> found = policyService.findCustomer(customerId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        LocalDate today = LocalDate.now(clock);
        List<Policy> policies = policyService.policiesOf(customerId);
        int tenureYears = Math.max(0, Period.between(found.get().customerSince(), today).getYears());
        List<PolicyType> products = policies.stream().map(Policy::type).distinct().toList();

        CustomerFacts facts = facts(policies, tenureYears, today);
        long start = System.nanoTime();
        try (TokenUsageScope tokens = TokenUsageScope.open()) {
            CustomerAssessment assessment;
            try {
                assessment = call(facts);
            } catch (RuntimeException e) {
                audit(claimId, facts, AssessmentSteps.reason(AssessmentSteps.CUSTOMER), start, tokens.usage());
                throw e;
            }
            CustomerView view = new CustomerView(customerId, products, tenureYears, assessment.valueTier(),
                    assessment.retentionRisk(), assessment.summary());
            audit(claimId, facts, AssessmentSteps.toStep(view), start, tokens.usage());
            return Optional.of(view);
        }
    }

    private CustomerAssessment call(CustomerFacts facts) {
        try {
            return agent.assess(facts);
        } catch (RuntimeException e) {
            throw new CustomerViewException("The model call failed or its answer cannot be mapped", e);
        }
    }

    /**
     * Records the call. The exception of a failed write carries no message of the model or of the log.
     */
    private void audit(UUID claimId, CustomerFacts facts, Object output, long startNanos,
            TokenUsageDetails tokenUsage) {
        try {
            long durationMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
            String details = mapper.writeValueAsString(new Details(config.modelName(),
                    promptVersions.of(CustomerViewAgent.class), facts, output, durationMs, tokenUsage));
            auditLog.record(claimId.toString(), ACTOR, ACTION, details);
        } catch (RuntimeException e) {
            throw new CustomerViewException("The customer view call could not be recorded in the audit log");
        }
    }

    private static CustomerFacts facts(List<Policy> policies, int tenureYears, LocalDate today) {
        List<PolicyFacts> facts = policies.stream()
                .map(policy -> new PolicyFacts(policy.type(), status(policy, today))).toList();
        return new CustomerFacts(tenureYears, policies.size(), facts);
    }

    private static PolicyStatus status(Policy policy, LocalDate today) {
        if (today.isBefore(policy.startDate())) {
            return PolicyStatus.NOT_STARTED;
        }
        return today.isAfter(policy.endDate()) ? PolicyStatus.EXPIRED : PolicyStatus.ACTIVE;
    }
}
