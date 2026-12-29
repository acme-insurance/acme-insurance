package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Map;
import java.util.Set;

/**
 * Replaces Payments by the switchable test double, and sets a short settle timeout and a short pause between attempts.
 */
public class SwitchablePaymentProfile implements QuarkusTestProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        return Set.of(SwitchablePaymentService.class);
    }

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("acme.claims.payments.settle-timeout", "2s", "acme.claims.consumer-retry.max-attempts", "3",
                "acme.claims.consumer-retry.delay", "10ms");
    }
}
