package org.acme.api.claims;

import java.util.List;

/**
 * What the photos of the claim show.
 *
 * @param damageType the kind of damage
 * @param severity how severe the damage is
 * @param affectedParts the damaged parts, empty when none
 * @param consistentWithDescription whether the photos match the description of the claim
 * @param rationale why the assessment says so
 */
public record DamageStep(String damageType, String severity, List<String> affectedParts,
        boolean consistentWithDescription, String rationale) {

    /**
     * Makes the affected parts immutable and never null.
     */
    public DamageStep {
        affectedParts = affectedParts == null ? List.of() : List.copyOf(affectedParts);
    }
}
