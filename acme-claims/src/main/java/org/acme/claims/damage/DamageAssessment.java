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
 */
public record DamageAssessment(DamageType damageType, Severity severity, List<String> affectedParts,
        boolean consistentWithDescription, String rationale) {

    /**
     * Requires the damage type, the severity and the rationale, and makes the affected parts immutable and never
     * null.
     */
    public DamageAssessment {
        Objects.requireNonNull(damageType, "damageType");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(rationale, "rationale");
        affectedParts = affectedParts == null ? List.of() : List.copyOf(affectedParts);
    }
}
