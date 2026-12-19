package org.acme.claims.payments;

import io.quarkus.test.junit.callback.QuarkusTestAfterEachCallback;
import io.quarkus.test.junit.callback.QuarkusTestMethodContext;

/**
 * Resets the switchable Payments double after each test.
 */
public class SwitchablePaymentReset implements QuarkusTestAfterEachCallback {

    @Override
    public void afterEach(QuarkusTestMethodContext context) {
        SwitchablePaymentService.reset();
    }
}
