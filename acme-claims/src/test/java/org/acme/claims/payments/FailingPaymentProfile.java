package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Set;

/**
 * Replaces Payments by a test double that fails on every payment.
 */
public class FailingPaymentProfile implements QuarkusTestProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        return Set.of(FailingPaymentService.class);
    }
}
