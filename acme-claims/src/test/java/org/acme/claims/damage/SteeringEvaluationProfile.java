package org.acme.claims.damage;

import org.acme.llm.StubChatModel;
import java.util.Map;

import io.quarkus.test.junit.QuarkusTestProfile;

/**
 * Removes the stub chat model, so the application calls the real OpenAI model with the key of
 * {@code OPENAI_API_KEY}.
 */
public class SteeringEvaluationProfile implements QuarkusTestProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("quarkus.arc.exclude-types", "org.acme.llm.StubChatModel");
    }
}
