package org.acme.api.claims;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What was decided for the claims of one garage. The counts and the totals cover every matching claim; only
 * {@code claimIds} is paged.
 *
 * @param decidedClaims the number of decided claims
 * @param approvedClaims how many of them were approved
 * @param rejectedClaims how many of them were rejected
 * @param approvedAmount the sum of the approved amounts, in EUR
 * @param paidAmount the sum of the payments the bank accepted, in EUR
 * @param claimsPerFraudLevel the number of claims per fraud level, every level present
 * @param automaticDecisions how many claims were decided by code
 * @param adjusterDecisions how many claims were decided by an adjuster
 * @param claimsWithRoutingReasons how many claims had at least one routing reason
 * @param claimsPerRoutingReason the number of claims per routing reason, empty when there is none
 * @param page the page number of {@code claimIds}, starting at 0
 * @param claimIds the ids of one page of claims, oldest decision first
 * @param adjusterClaimIds the ids of {@code claimIds} decided by an adjuster, in the same order
 */
public record DecidedClaimsSummaryResponse(long decidedClaims, long approvedClaims, long rejectedClaims,
        BigDecimal approvedAmount, BigDecimal paidAmount, Map<FraudLevel, Long> claimsPerFraudLevel,
        long automaticDecisions, long adjusterDecisions, long claimsWithRoutingReasons,
        Map<String, Long> claimsPerRoutingReason, int page, List<UUID> claimIds,
        List<UUID> adjusterClaimIds) {

    /**
     * Makes the maps and the list immutable and never null.
     */
    public DecidedClaimsSummaryResponse {
        claimsPerFraudLevel = claimsPerFraudLevel == null ? Map.of() : Map.copyOf(claimsPerFraudLevel);
        claimsPerRoutingReason = claimsPerRoutingReason == null ? Map.of() : Map.copyOf(claimsPerRoutingReason);
        claimIds = claimIds == null ? List.of() : List.copyOf(claimIds);
        adjusterClaimIds = adjusterClaimIds == null ? List.of() : List.copyOf(adjusterClaimIds);
    }
}
