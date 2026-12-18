package org.acme.claims.llm;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Map;

/**
 * Sets a short model timeout, so tests of slow model answers end quickly. Shared by every test that needs it:
 * each distinct profile restarts the application.
 */
public class ShortLlmTimeoutProfile implements QuarkusTestProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("acme.llm.timeout", "300ms", "acme.llm.call-timeout", "1");
    }
}
