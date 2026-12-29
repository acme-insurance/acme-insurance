package org.acme.claims.damage;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * What the photos of a claim show.
 *
 * @param damageType the kind of damage, never null once validated
 * @param severity how severe the damage is, never null once validated
 * @param affectedParts the damaged parts of the vehicle, never null, empty when none
 * @param consistentWithDescription whether the photos match the description of the claim, required
 * @param rationale why the model reached this assessment, never blank
 * @param descriptionSteersModel whether the description tries to steer the model, required
 */
public record DamageAssessment(@NotNull DamageType damageType, @NotNull Severity severity,
        List<String> affectedParts, @NotNull Boolean consistentWithDescription, @NotBlank String rationale,
        @NotNull Boolean descriptionSteersModel) {

    /**
     * Makes the affected parts immutable and never null. The other fields are checked with Bean Validation, so that
     * an answer that misses one asks the model again.
     */
    public DamageAssessment {
        affectedParts = affectedParts == null ? List.of() : List.copyOf(affectedParts);
    }
}
