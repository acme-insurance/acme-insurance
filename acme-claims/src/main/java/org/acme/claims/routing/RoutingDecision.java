package org.acme.claims.routing;

import java.util.List;

/**
 * Where a proposal goes, with the reasons.
 *
 * @param toAdjuster {@code true} when an adjuster must look at the claim
 * @param reasons why the claim goes to the adjuster, empty for an automatic decision
 */
public record RoutingDecision(boolean toAdjuster, List<String> reasons) {

    /**
     * Makes the reasons immutable and never null.
     */
    public RoutingDecision {
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
    }
}
