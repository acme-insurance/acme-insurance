package org.acme.api.claims;

/**
 * The proposal built by the automatic assessment of a claim, with the rationale of each step.
 *
 * @param estimate the extracted estimate
 * @param damage the damage assessment
 * @param coverage the coverage result
 * @param fraud the fraud assessment
 * @param customer the customer view
 */
public record ProposalResponse(EstimateStep estimate, DamageStep damage, CoverageStep coverage, FraudStep fraud,
        CustomerStep customer) {
}
