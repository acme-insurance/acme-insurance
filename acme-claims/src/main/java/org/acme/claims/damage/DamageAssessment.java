package org.acme.claims.damage;

import java.util.List;

/**
 * What the photos of a claim show.
 *
 * @param damageType the kind of damage
 * @param severity how severe the damage is
 * @param affectedParts the damaged parts of the vehicle, never null, empty when none
 * @param consistentWithDescription whether the photos match the description of the claim
 * @param rationale why the model reached this assessment
 */
public record DamageAssessment(DamageType damageType, Severity severity, List<String> affectedParts,
        boolean consistentWithDescription, String rationale) {

    /**
     * Makes the affected parts immutable and never null.
     */
    public DamageAssessment {
        affectedParts = affectedParts == null ? List.of() : List.copyOf(affectedParts);
    }
}
