package org.acme.claims.assessment;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Map;

/**
 * Sets a token budget of 100 per claim, so a stub model that reports 60 tokens per call spends it in two calls.
 */
public class TokenBudgetProfile implements QuarkusTestProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("acme.claims.token-budget", "100");
    }
}
