package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Map;
import java.util.Set;

/**
 * Holds the payment, so the instance never settles, and sets a short settle timeout.
 */
public class SettleTimeoutProfile extends HeldPaymentProfile implements QuarkusTestProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        return Set.of(HeldPaymentService.class);
    }

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("acme.claims.payments.settle-timeout", "2s");
    }
}
