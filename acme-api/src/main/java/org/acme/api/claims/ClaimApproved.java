package org.acme.api.claims;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Event emitted when an adjuster approves a claim. Other applications use it to pay the claim and update the
 * customer.
 *
 * @param claimId the claim id
 * @param policyNumber the policy number of the claim
 * @param customerId the policyholder's customer id
 * @param amount the approved amount
 * @param currency the ISO 4217 currency code of the amount
 * @param approvedAt when the claim was approved
 * @param incidentType the kind of incident, copied from the claim
 * @param region the ISO 3166-2 code of the region where the risk is insured, copied from the policy
 */
public record ClaimApproved(UUID claimId, String policyNumber, String customerId, BigDecimal amount, String currency,
        Instant approvedAt, IncidentType incidentType, String region) {
}
