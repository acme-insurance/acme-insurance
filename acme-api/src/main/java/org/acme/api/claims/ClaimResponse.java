package org.acme.api.claims;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A registered claim as exposed by the Claims REST API.
 *
 * @param proposal the proposal of the assessment, {@code null} until the claim is {@code PROPOSED}
 * @param failure why the assessment failed, {@code null} unless the claim is {@code ASSESSMENT_FAILED}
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
        AssessmentFailure failure) {
}
