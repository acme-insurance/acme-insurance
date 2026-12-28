package org.acme.api.claims;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * A claim in the adjuster queue, with what the adjuster needs to pick it up.
 *
 * @param id the claim id
 * @param payableAmount the amount Acme would pay, in euros, null if the assessment failed
 * @param fraudLevel the fraud level, null if the proposal has no fraud step
 * @param valueTier the customer value tier, null if the stored proposal has no customer step
 * @param routingReasons why the claim needs an adjuster, empty if none
 */
public record AdjusterClaimResponse(UUID id, BigDecimal payableAmount, FraudLevel fraudLevel, ValueTier valueTier,
        List<String> routingReasons) {

    /**
     * Makes the reasons immutable and never null.
     */
    public AdjusterClaimResponse {
        routingReasons = routingReasons == null ? List.of() : List.copyOf(routingReasons);
    }
}
