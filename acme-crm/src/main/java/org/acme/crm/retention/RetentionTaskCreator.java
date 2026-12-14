package org.acme.crm.retention;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.acme.crm.policy.ActivePolicies;

import java.time.Instant;
import java.util.UUID;

/**
 * Opens a retention task when a claim is rejected for a customer who holds enough active policies. It is plain code:
 * no model is called.
 */
@ApplicationScoped
public class RetentionTaskCreator {

    private final ActivePolicies policies;
    private final RetentionConfig config;

    public RetentionTaskCreator(ActivePolicies policies, RetentionConfig config) {
        this.policies = policies;
        this.config = config;
    }

    /**
     * Opens a task for the rejected claim if the customer has at least the configured number of active policies and
     * no task exists yet for the claim.
     *
     * @param customerId the customer id
     * @param claimId the rejected claim
     * @return true if a task was opened
     */
    @Transactional
    public boolean openIfAtRisk(String customerId, UUID claimId) {
        int active = policies.countActive(customerId);
        if (active < config.retentionMinPolicies() || RetentionTaskEntity.existsByClaimId(claimId)) {
            return false;
        }
        RetentionTaskEntity task = new RetentionTaskEntity();
        task.customerId = customerId;
        task.claimId = claimId;
        task.reason = "Claim rejected for a customer with " + active + " active policies";
        task.createdAt = Instant.now();
        task.status = RetentionTaskStatus.OPEN;
        task.persist();
        return true;
    }
}
