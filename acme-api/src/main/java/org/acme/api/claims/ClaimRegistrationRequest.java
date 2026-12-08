package org.acme.api.claims;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/**
 * Request to register a claim. Documents are referenced by id from the Documents service.
 */
public record ClaimRegistrationRequest(
        @NotBlank @Size(max = 50) String policyNumber,
        @NotNull @PastOrPresent LocalDate incidentDate,
        @NotNull IncidentType incidentType,
        @NotBlank @Size(max = 2000) String description,
        @NotNull @Size(min = 1, max = 10) List<@NotBlank @Size(max = 100) String> documentIds) {
}
