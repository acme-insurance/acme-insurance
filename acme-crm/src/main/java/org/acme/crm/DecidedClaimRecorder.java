package org.acme.crm;

import jakarta.enterprise.context.ApplicationScoped;
import io.quarkus.narayana.jta.QuarkusTransaction;
import org.acme.api.claims.IncidentType;
import org.acme.crm.offer.HailOfferCreator;
import org.acme.agentcall.AgentCallException;
import org.acme.crm.retention.RetentionTaskCreator;

import org.jboss.logging.Logger;

import java.time.Instant;
import java.util.UUID;

/**
 * Stores decided claims as customer interactions. Delivery is at least once, so a message already stored, known by
 * its {@code outbox-id}, is ignored.
 */
@ApplicationScoped
public class DecidedClaimRecorder {

    private static final Logger LOG = Logger.getLogger(DecidedClaimRecorder.class);

    private final RetentionTaskCreator retention;
    private final HailOfferCreator hailOffers;

    public DecidedClaimRecorder(RetentionTaskCreator retention, HailOfferCreator hailOffers) {
        this.retention = retention;
        this.hailOffers = hailOffers;
    }

    /**
     * Stores one decided claim, unless a message with the same outbox id was already stored. The interaction is
     * stored in its own transaction. The offer of an approved hail claim is written afterwards, with no transaction
     * open during the model call, and a failed offer agent call never undoes the interaction. A duplicate message still leads
     * to an offer when the claim has none.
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
    public boolean record(String outboxId, String customerId, UUID claimId, String policyNumber,
            InteractionOutcome outcome, Instant decidedAt, IncidentType incidentType) {
        boolean stored = storeOnce(outboxId, customerId, claimId, policyNumber, outcome, decidedAt);
        if (outcome == InteractionOutcome.APPROVED) {
            proposeOffer(customerId, claimId, policyNumber, incidentType);
        }
        return stored;
    }

    /**
     * Stores the interaction in its own transaction. A failure is a duplicate, not an error, when a concurrent
     * delivery of the same message won the race on the unique constraint.
     */
    private boolean storeOnce(String outboxId, String customerId, UUID claimId, String policyNumber,
            InteractionOutcome outcome, Instant decidedAt) {
        try {
            return QuarkusTransaction.requiringNew().call(() -> storeInteraction(outboxId, customerId, claimId,
                    policyNumber, outcome, decidedAt));
        } catch (RuntimeException e) {
            if (isStored(outboxId)) {
                return false;
            }
            LOG.errorf(e, "Cannot store the interaction of claim %s", claimId);
            throw e;
        }
    }

    private boolean storeInteraction(String outboxId, String customerId, UUID claimId, String policyNumber,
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
     * Only a failed offer agent call is tolerated: it is logged with the claim id, and the agent call is recorded the call
     * in the audit log. Any other failure, such as a failure to store the offer, reaches the channel failure strategy.
     */
    private void proposeOffer(String customerId, UUID claimId, String policyNumber, IncidentType incidentType) {
        try {
            hailOffers.proposeIfEligible(customerId, claimId, policyNumber, incidentType);
        } catch (AgentCallException e) {
            LOG.errorf(e, "Cannot write the hail offer of claim %s", claimId);
        } catch (RuntimeException e) {
            LOG.errorf(e, "Cannot store the hail offer of claim %s", claimId);
            throw e;
        }
    }

    /**
     * Tells whether a message with this outbox id was already stored.
     *
     * @param outboxId the value of the {@code outbox-id} header
     * @return true if an interaction with this outbox id exists
     */
    public boolean isStored(String outboxId) {
        return QuarkusTransaction.requiringNew().call(() -> InteractionEntity.existsByOutboxId(outboxId));
    }
}
