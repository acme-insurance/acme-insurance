package org.acme.crm;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.acme.api.claims.IncidentType;
import org.acme.crm.offer.HailOfferCreator;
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
    private final HailOfferCreator hailOffers;

    public DecidedClaimRecorder(RetentionTaskCreator retention, HailOfferCreator hailOffers) {
        this.retention = retention;
        this.hailOffers = hailOffers;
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
     * @param incidentType the incident type of an approved claim, {@code null} when unknown or rejected
     * @return true if an interaction was stored, false if the message was a duplicate
     */
    @Transactional
    public boolean record(String outboxId, String customerId, UUID claimId, String policyNumber,
            InteractionOutcome outcome, Instant decidedAt, IncidentType incidentType) {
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
        } else {
            hailOffers.proposeIfEligible(customerId, claimId, policyNumber, incidentType);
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
