package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Set;

/**
 * Replaces Payments by a test double that holds the payment until the test releases it.
 */
public class HeldPaymentProfile implements QuarkusTestProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        return Set.of(HeldPaymentService.class);
    }
}
