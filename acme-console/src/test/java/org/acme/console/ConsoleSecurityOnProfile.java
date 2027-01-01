package org.acme.console;

import io.quarkus.test.junit.QuarkusTestProfile;
import java.util.Map;

/**
 * Turns security on in the console.
 */
public class ConsoleSecurityOnProfile implements QuarkusTestProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("acme.security.enabled", "true");
    }
}
