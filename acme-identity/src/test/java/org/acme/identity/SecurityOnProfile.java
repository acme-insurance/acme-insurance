package org.acme.identity;

import java.util.Map;

import io.quarkus.test.junit.QuarkusTestProfile;

/**
 * Turns security on.
 */
public class SecurityOnProfile implements QuarkusTestProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("acme.security.enabled", "true");
    }
}
