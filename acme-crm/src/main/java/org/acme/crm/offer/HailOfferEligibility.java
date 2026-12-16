package org.acme.crm.offer;

import java.time.Clock;
import java.time.LocalDate;

import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.IncidentType;
import org.acme.crm.policy.PolicyFacts;
import org.acme.crm.policy.PolicyOption;
import org.acme.crm.policy.ProductType;

/**
 * Decides if a customer is eligible for the hail protection offer.
 */
@ApplicationScoped
public class HailOfferEligibility {

    private final Clock clock;

    public HailOfferEligibility(Clock clock) {
        this.clock = clock;
    }

    /**
     * Checks the eligibility for the hail protection offer after an approved claim.
     *
     * @param facts the facts of the policy of the claim
     * @param incidentType the incident type of the approved claim
     * @return true when the claim is a hail claim on an active car policy without hail protection
     */
    public boolean isEligible(PolicyFacts facts, IncidentType incidentType) {
        if (incidentType != IncidentType.HAIL) {
            return false;
        }
        if (facts.productType() != ProductType.CAR || facts.options().contains(PolicyOption.HAIL_PROTECTION)) {
            return false;
        }
        LocalDate today = LocalDate.now(clock);
        return !today.isBefore(facts.startDate()) && !today.isAfter(facts.endDate());
    }
}
