package org.acme.pricing.risk;

import java.math.BigDecimal;

import org.acme.api.claims.IncidentType;

/**
 * Typed facts about a loss, the only input of the risk agent. It holds no name, customer id, policy number or claim
 * id.
 *
 * @param incidentType the kind of incident of the loss
 * @param region the ISO 3166-2 code of the region of the policy
 * @param regionLosses the number of losses of this incident type in the region over the exposure period
 * @param regionTotal the sum of those losses, in euros
 * @param policyLosses the number of losses stored for the policy
 */
public record RiskFacts(IncidentType incidentType, String region, long regionLosses, BigDecimal regionTotal,
        long policyLosses) {
}
