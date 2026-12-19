package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Map;

/**
 * Makes the fake bank reject the payments of Marie's policy and sets a short listener timeout.
 */
public class ListenerTimeoutProfile extends InvalidIbanProfile implements QuarkusTestProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("acme.payments.fake.invalid-iban-policies", "CAR-2024-0042",
                "acme.claims.payments.listener-timeout", "1s");
    }
}
