package org.acme.crm.offer;

import jakarta.enterprise.context.ApplicationScoped;
import io.quarkus.narayana.jta.QuarkusTransaction;
import org.acme.agentcall.AgentCallException;
import org.acme.agentcall.AgentCallShedException;
import org.acme.agentcall.ModelErrors;
import org.acme.api.claims.IncidentType;
import org.jboss.logging.Logger;
import org.acme.crm.policy.ActivePolicies;
import org.acme.crm.policy.PolicyFacts;

import java.time.Instant;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Stores a proposed hail protection offer after an approved hail claim, when the customer is eligible. When the offer agent is
 * shed or fails with a transient model error, the offer is stored as {@code DEFERRED} with its facts and {@link DeferredOfferRetry} writes it later. Nothing
 * is sent.
 */
@ApplicationScoped
public class HailOfferCreator {

    private static final Logger LOG = Logger.getLogger(HailOfferCreator.class);

    private final ActivePolicies policies;
    private final HailOfferEligibility eligibility;
    private final OfferAgent agent;

    public HailOfferCreator(ActivePolicies policies, HailOfferEligibility eligibility, OfferAgent agent) {
        this.policies = policies;
        this.eligibility = eligibility;
        this.agent = agent;
    }

    /**
     * Stores an offer for the claim if it is an eligible hail claim, no offer exists yet for it, and both the
     * years-as-customer and the months-before-renewal values are known. It runs with no transaction open during the
     * model call: the offer is stored afterwards, in its own transaction. The caller must not hold a transaction.
     *
     * @param customerId the customer id
     * @param claimId the approved claim
     * @param policyNumber the policy number of the claim
     * @param incidentType the incident type of the claim, may be {@code null}
     * @return true if an offer was stored
     * @throws IllegalStateException if a transaction is active
     */
    public boolean proposeIfEligible(String customerId, UUID claimId, String policyNumber,
            IncidentType incidentType) {
        if (QuarkusTransaction.isActive()) {
            throw new IllegalStateException("proposeIfEligible must be called with no transaction open");
        }
        if (incidentType != IncidentType.HAIL || existsOffer(claimId)) {
            return false;
        }
        Optional<PolicyFacts> facts = policies.findFacts(policyNumber);
        if (facts.isEmpty() || !eligibility.isEligible(facts.get(), incidentType)) {
            return false;
        }
        OptionalInt years = policies.yearsAsCustomer(customerId);
        OptionalInt months = policies.monthsBeforeRenewal(policyNumber);
        if (years.isEmpty() || months.isEmpty()) {
            return false;
        }
        OfferFacts offerFacts = new OfferFacts(facts.get().productType(), years.getAsInt(), months.getAsInt());
        HailOffer offer = writeOrDefer(claimId, offerFacts);
        QuarkusTransaction.requiringNew().run(() -> store(customerId, claimId, policyNumber, offerFacts, offer));
        return true;
    }

    /**
     * Calls the offer agent. A shed call or a call that failed with a transient model error gives {@code null}: the
     * offer is then stored as deferred. Any other failure is thrown.
     */
    private HailOffer writeOrDefer(UUID claimId, OfferFacts facts) {
        try {
            return agent.write(claimId.toString(), facts);
        } catch (AgentCallShedException e) {
            LOG.infof("Offer agent shed, offer of claim %s deferred", claimId);
            return null;
        } catch (AgentCallException e) {
            if (!ModelErrors.isTransient(e)) {
                throw e;
            }
            LOG.infof("Transient model error, offer of claim %s deferred", claimId);
            return null;
        }
    }

    private static boolean existsOffer(UUID claimId) {
        return QuarkusTransaction.requiringNew().call(() -> HailOfferEntity.existsByClaimId(claimId));
    }

    private static void store(String customerId, UUID claimId, String policyNumber, OfferFacts facts,
            HailOffer offer) {
        HailOfferEntity entity = new HailOfferEntity();
        entity.claimId = claimId;
        entity.customerId = customerId;
        entity.policyNumber = policyNumber;
        entity.productType = facts.productType();
        entity.yearsAsCustomer = facts.yearsAsCustomer();
        entity.monthsBeforeRenewal = facts.monthsBeforeRenewal();
        if (offer == null) {
            entity.status = HailOfferStatus.DEFERRED;
        } else {
            entity.text = offer.text();
            entity.rationale = offer.rationale();
            entity.status = HailOfferStatus.PROPOSED;
        }
        entity.createdAt = Instant.now();
        entity.persist();
    }
}
