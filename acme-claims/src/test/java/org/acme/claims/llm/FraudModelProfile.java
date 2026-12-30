package org.acme.claims.llm;

import java.util.Map;

import io.quarkus.test.junit.QuarkusTestProfile;

/**
 * Moves the fraud agent to its own model and prices both models. Used by {@link AgentModelTest}.
 */
public class FraudModelProfile implements QuarkusTestProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of(
                "acme.llm.model-name", "gpt-4o-mini",
                "acme.llm.models.FraudAgent", "gpt-4o",
                "acme.llm.prices.\"gpt-4o-mini\".input-per-million", "1000",
                "acme.llm.prices.\"gpt-4o-mini\".output-per-million", "2000",
                "acme.llm.prices.\"gpt-4o\".input-per-million", "10000",
                "acme.llm.prices.\"gpt-4o\".output-per-million", "20000");
    }
}
