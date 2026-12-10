package org.acme.claims.customerview;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;

import io.quarkus.virtual.threads.VirtualThreads;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.acme.claims.llm.LlmCalls;
import org.acme.claims.llm.LlmConfig;
import org.acme.claims.policy.Customer;
import org.acme.claims.policy.Policy;
import org.acme.claims.policy.PolicyService;
import org.acme.claims.policy.PolicyType;

/**
 * {@link CustomerViewAgent} backed by the {@link CustomerViewAiService}. Code derives the products and the tenure; the
 * model answers the value tier, the retention risk and the summary. The prompt holds only the product type and status
 * of each policy, the tenure and the number of policies: no medical data, no names, no identifiers.
 */
@ApplicationScoped
public class LlmCustomerViewAgent implements CustomerViewAgent {

    private final PolicyService policyService;
    private final CustomerViewAiService aiService;
    private final Clock clock;
    private final LlmCalls calls;

    /**
     * Creates the agent.
     *
     * @param policyService source of the customer and policy data
     * @param aiService     the AI Service that calls the model
     * @param clock         the clock used to compute the tenure
     * @param config        LLM configuration, including the timeout
     * @param executor      the Quarkus virtual-thread executor running the model call
     */
    @Inject
    public LlmCustomerViewAgent(PolicyService policyService, CustomerViewAiService aiService, Clock clock,
            LlmConfig config, @VirtualThreads ExecutorService executor) {
        this.policyService = policyService;
        this.aiService = aiService;
        this.clock = clock;
        this.calls = new LlmCalls(config, executor);
    }

    @Override
    public Optional<CustomerView> describe(String customerId) {
        Optional<Customer> found = policyService.findCustomer(customerId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        LocalDate today = LocalDate.now(clock);
        List<Policy> policies = policyService.policiesOf(customerId);
        int tenureYears = Math.max(0, Period.between(found.get().customerSince(), today).getYears());
        List<PolicyType> products = policies.stream().map(Policy::type).distinct().toList();

        CustomerAssessment assessment;
        try {
            assessment = aiService.assess(facts(policies, tenureYears, today));
        } catch (RuntimeException e) {
            throw new CustomerViewException("The model call failed or its answer cannot be mapped", e);
        }
        if (assessment == null || assessment.valueTier() == null || assessment.retentionRisk() == null
                || assessment.summary() == null || assessment.summary().isBlank()) {
            throw new CustomerViewException("The model answer is incomplete");
        }
        return Optional.of(new CustomerView(customerId, products, tenureYears, assessment.valueTier(),
                assessment.retentionRisk(), assessment.summary()));
    }

    private static String facts(List<Policy> policies, int tenureYears, LocalDate today) {
        StringBuilder facts = new StringBuilder();
        facts.append("Tenure: ").append(tenureYears).append(" years\n");
        facts.append("Number of policies: ").append(policies.size()).append('\n');
        for (Policy policy : policies) {
            facts.append("- ").append(policy.type()).append(", ").append(status(policy, today)).append('\n');
        }
        return facts.toString();
    }

    private static String status(Policy policy, LocalDate today) {
        if (today.isBefore(policy.startDate())) {
            return "NOT_STARTED";
        }
        return today.isAfter(policy.endDate()) ? "EXPIRED" : "ACTIVE";
    }
}
