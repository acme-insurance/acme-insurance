package org.acme.claims;

/**
 * Builds stored proposals for decision tests.
 */
final class Proposals {

    private Proposals() {
    }

    /**
     * A proposal whose estimate total is the given amount and whose coverage is paid or denied.
     *
     * @param estimateTotal the estimate total in euros, for example {@code "5100.00"}
     * @param covered whether the coverage check passed
     * @return the proposal as stored JSON
     */
    static String withEstimateTotal(String estimateTotal, boolean covered) {
        return """
                {"estimate":{"garageName":"Garage Dupont","vehiclePlate":"AB-123-CD","lineItems":[],
                "total":%s,"currency":"EUR","consistent":true,"rationale":"Totals match"},
                "damage":{"damageType":"HAIL","severity":"MEDIUM","affectedParts":["roof"],
                "consistentWithDescription":true,"rationale":"Matches the description"},
                "coverage":{"covered":%s,"payableAmount":%s,"deductible":200.00,"rationale":"Checked"}}
                """.formatted(estimateTotal, covered, covered ? "4800.00" : "0.00");
    }

    /**
     * A covered proposal with a large estimate, for tests that do not look at the limit.
     *
     * @return the proposal as stored JSON
     */
    static String generous() {
        return withEstimateTotal("10000.00", true);
    }
}
