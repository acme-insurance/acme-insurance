package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Map;
import java.util.Set;

/**
 * Makes the fake bank reject the payments of Marie's policy, sets a short listener timeout, and replaces the recorder of
 * the payment answer by a double that fails only when a test asks for it.
 */
public class InvalidIbanProfile implements QuarkusTestProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        return Set.of(FailingClaimPaymentRecorder.class);
    }

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("acme.payments.fake.invalid-iban-policies", "CAR-2024-0042",
                "acme.claims.payments.listener-timeout", "1s");
    }
}
