package org.acme.crm.offer;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.acme.api.claims.IncidentType;
import org.acme.crm.policy.ActivePolicies;
import org.acme.crm.policy.PolicyFacts;

import java.time.Instant;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Stores a proposed hail protection offer after an approved hail claim, when the customer is eligible. Nothing is
 * sent.
 */
@ApplicationScoped
public class HailOfferCreator {

    private final ActivePolicies policies;
    private final HailOfferEligibility eligibility;
    private final HailOfferWriter writer;

    public HailOfferCreator(ActivePolicies policies, HailOfferEligibility eligibility, HailOfferWriter writer) {
        this.policies = policies;
        this.eligibility = eligibility;
        this.writer = writer;
    }

    /**
     * Stores an offer for the claim if it is an eligible hail claim, no offer exists yet for it, and both the
     * years-as-customer and the months-before-renewal values are known. It joins the transaction of the caller.
     *
     * @param customerId the customer id
     * @param claimId the approved claim
     * @param policyNumber the policy number of the claim
     * @param incidentType the incident type of the claim, may be {@code null}
     * @return true if an offer was stored
     */
    @Transactional
    public boolean proposeIfEligible(String customerId, UUID claimId, String policyNumber,
            IncidentType incidentType) {
        if (incidentType != IncidentType.HAIL || HailOfferEntity.existsByClaimId(claimId)) {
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
        HailOffer offer = writer.write(offerFacts, claimId.toString());
        HailOfferEntity entity = new HailOfferEntity();
        entity.claimId = claimId;
        entity.customerId = customerId;
        entity.policyNumber = policyNumber;
        entity.text = offer.text();
        entity.rationale = offer.rationale();
        entity.status = HailOfferStatus.PROPOSED;
        entity.createdAt = Instant.now();
        entity.persist();
        return true;
    }
}
