package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.HashMap;
import java.util.Map;

/**
 * Makes the fake bank reject the payments of Marie's policy and sets a short listener timeout.
 */
public class ListenerTimeoutProfile extends InvalidIbanProfile implements QuarkusTestProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        Map<String, String> overrides = new HashMap<>(super.getConfigOverrides());
        overrides.put("acme.claims.payments.listener-timeout", "1s");
        return overrides;
    }
}
