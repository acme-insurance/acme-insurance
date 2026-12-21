package org.acme.claims;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Map;

/**
 * Keeps the scheduler on and runs the recovery job every second, so a test can wait for a run instead of calling it.
 */
public class SchedulerProfile implements QuarkusTestProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("acme.claims.recovery-interval", "1s");
    }
}
