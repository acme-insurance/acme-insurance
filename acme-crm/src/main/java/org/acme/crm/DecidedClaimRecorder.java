package org.acme.crm;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.acme.crm.retention.RetentionTaskCreator;

import java.time.Instant;
import java.util.UUID;

/**
 * Stores decided claims as customer interactions. Delivery is at least once, so a message already stored, known by
 * its {@code outbox-id}, is ignored.
 */
@ApplicationScoped
public class DecidedClaimRecorder {

    private final RetentionTaskCreator retention;

    public DecidedClaimRecorder(RetentionTaskCreator retention) {
        this.retention = retention;
    }

    /**
     * Stores one decided claim, unless a message with the same outbox id was already stored.
     *
     * @param outboxId the value of the {@code outbox-id} header
     * @param customerId the customer id
     * @param claimId the claim id
     * @param policyNumber the policy number
     * @param outcome the decision
     * @param decidedAt when the claim was decided
     * @return true if an interaction was stored, false if the message was a duplicate
     */
    @Transactional
    public boolean record(String outboxId, String customerId, UUID claimId, String policyNumber,
            InteractionOutcome outcome, Instant decidedAt) {
        if (InteractionEntity.existsByOutboxId(outboxId)) {
            return false;
        }
        InteractionEntity interaction = new InteractionEntity();
        interaction.outboxId = outboxId;
        interaction.customerId = customerId;
        interaction.claimId = claimId;
        interaction.policyNumber = policyNumber;
        interaction.outcome = outcome;
        interaction.decidedAt = decidedAt;
        interaction.persist();
        if (outcome == InteractionOutcome.REJECTED) {
            retention.openIfAtRisk(customerId, claimId);
        }
        return true;
    }

    /**
     * Tells whether a message with this outbox id was already stored.
     *
     * @param outboxId the value of the {@code outbox-id} header
     * @return true if an interaction with this outbox id exists
     */
    @Transactional
    public boolean isStored(String outboxId) {
        return InteractionEntity.existsByOutboxId(outboxId);
    }
}
