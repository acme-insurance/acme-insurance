package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Map;
import java.util.Set;

/**
 * Replaces Payments by the switchable test double, and sets a short settle timeout.
 */
public class SwitchablePaymentProfile implements QuarkusTestProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        return Set.of(SwitchablePaymentService.class);
    }

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("acme.claims.payments.settle-timeout", "2s");
    }
}
