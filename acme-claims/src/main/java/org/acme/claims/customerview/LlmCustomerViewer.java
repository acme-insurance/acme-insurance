package org.acme.claims.customerview;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import org.acme.claims.policy.Customer;
import org.acme.claims.policy.Policy;
import org.acme.claims.policy.PolicyService;
import org.acme.claims.policy.PolicyType;

/**
 * {@link CustomerViewer} backed by the {@link CustomerViewAgent}. Code derives the products and the tenure; the
 * model answers the value tier, the retention risk and the summary. The prompt holds only the product type and status
 * of each policy, the tenure and the number of policies: no medical data, no names, no identifiers.
 */
@ApplicationScoped
public class LlmCustomerViewer implements CustomerViewer {

    private final PolicyService policyService;
    private final CustomerViewAgent agent;
    private final Clock clock;

    /**
     * Creates the viewer.
     *
     * @param policyService source of the customer and policy data
     * @param agent         the AI Service that calls the model
     * @param clock         the clock used to compute the tenure
     */
    public LlmCustomerViewer(PolicyService policyService, CustomerViewAgent agent, Clock clock) {
        this.policyService = policyService;
        this.agent = agent;
        this.clock = clock;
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
        CustomerAssessment assessment = agent.assess(claimId.toString(), facts);
        return Optional.of(new CustomerView(customerId, products, tenureYears, assessment.valueTier(),
                assessment.retentionRisk(), assessment.summary()));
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
