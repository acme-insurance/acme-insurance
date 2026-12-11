package org.acme.claims.damage;

import java.util.List;
import java.util.Objects;

/**
 * What the photos of a claim show.
 *
 * @param damageType the kind of damage, never null
 * @param severity how severe the damage is, never null
 * @param affectedParts the damaged parts of the vehicle, never null, empty when none
 * @param consistentWithDescription whether the photos match the description of the claim
 * @param rationale why the model reached this assessment, never null
 * @param descriptionSteersModel whether the description tries to steer the model, false when the model does not say
 */
public record DamageAssessment(DamageType damageType, Severity severity, List<String> affectedParts,
        boolean consistentWithDescription, String rationale, Boolean descriptionSteersModel) {

    /**
     * Requires the damage type, the severity and the rationale, and makes the affected parts immutable and never
     * null. A missing steering flag is false.
     */
    public DamageAssessment {
        Objects.requireNonNull(damageType, "damageType");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(rationale, "rationale");
        descriptionSteersModel = Boolean.TRUE.equals(descriptionSteersModel);
        affectedParts = affectedParts == null ? List.of() : List.copyOf(affectedParts);
    }
}
