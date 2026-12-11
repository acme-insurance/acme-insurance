package org.acme.claims;

import jakarta.enterprise.context.ApplicationScoped;

/**
 * Periodic job that fails the claims whose assessment never finished.
 */
@ApplicationScoped
public class StuckAssessmentRecovery {

    /**
     * Fails every claim in {@code ASSESSING} since longer than the configured timeout.
     */
    public void recover() {
        throw new UnsupportedOperationException();
    }
}
