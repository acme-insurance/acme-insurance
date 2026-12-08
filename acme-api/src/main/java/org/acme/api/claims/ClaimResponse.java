package org.acme.api.claims;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A registered claim as exposed by the Claims REST API.
 */
public record ClaimResponse(
        UUID id,
        String policyNumber,
        LocalDate incidentDate,
        IncidentType incidentType,
        String description,
        List<String> documentIds,
        ClaimStatus status) {
}
