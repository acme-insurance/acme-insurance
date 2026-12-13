package org.acme.api.claims;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A registered claim as exposed by the Claims REST API.
 *
 * @param proposal the proposal of the assessment, {@code null} until the assessment succeeds
 * @param failure why the assessment failed, {@code null} unless the claim is {@code ASSESSMENT_FAILED}
 * @param decision the adjuster's decision, {@code null} until the claim is decided
 * @param reserveAmount the money set aside for the claim, in euros: the payable amount once proposed, the
 *        approved amount after an approval, zero after a rejection, {@code null} before the proposal
 */
public record ClaimResponse(
        UUID id,
        String policyNumber,
        LocalDate incidentDate,
        IncidentType incidentType,
        String description,
        List<String> documentIds,
        ClaimStatus status,
        ProposalResponse proposal,
        AssessmentFailure failure,
        DecisionResponse decision,
        BigDecimal reserveAmount) {
}
