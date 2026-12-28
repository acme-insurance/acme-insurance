package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Map;
import java.util.Set;

/**
 * Replaces the recorder of the payment answer by a double that fails its first call for a claim, and makes the fake
 * bank reject the payments of Marie's policy.
 */
public class FailingRecorderProfile implements QuarkusTestProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        return Set.of(FailOnceClaimPaymentRecorder.class);
    }

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("acme.payments.fake.invalid-iban-policies", "CAR-2024-0042");
    }
}
