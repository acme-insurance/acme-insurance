package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Set;

/**
 * Replaces Payments by a test double whose payment and lookup both fail.
 */
public class LookupFailingPaymentProfile implements QuarkusTestProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        return Set.of(LookupFailingPaymentService.class);
    }
}
