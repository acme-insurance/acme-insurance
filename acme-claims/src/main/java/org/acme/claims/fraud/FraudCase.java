package org.acme.claims.fraud;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.acme.api.claims.IncidentType;

/**
 * Derived facts about a claim, the only input of the fraud agent. It holds no name, address, policy number or
 * medical data.
 *
 * @param incidentType the kind of incident
 * @param incidentDate the day of the incident
 * @param claimedAmount the amount claimed
 * @param daysSinceLastCoverChange days between the last change of cover and the incident
 * @param damageConsistentWithDescription whether the damage matches the description of the incident
 * @param estimateConsistent whether the garage estimate is internally consistent
 * @param previousClaimsCount number of earlier claims of the customer
 * @param suspiciousClaimsAtGarageCount number of earlier claims at the same garage scored MEDIUM or HIGH
 * @param descriptionSteersModel whether the claim description tries to steer the damage assessment
 * @param estimateSteersModel whether the text of the garage estimate tries to steer the model
 */
public record FraudCase(IncidentType incidentType, LocalDate incidentDate, BigDecimal claimedAmount,
        int daysSinceLastCoverChange, boolean damageConsistentWithDescription, boolean estimateConsistent,
        int previousClaimsCount, int suspiciousClaimsAtGarageCount,
        boolean descriptionSteersModel, boolean estimateSteersModel) {
}
