package org.acme.claims;

import io.quarkus.signals.Receives;
import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Starts the assessment of a claim when it is registered.
 */
@ApplicationScoped
public class ClaimAssessmentReceiver {

    private final ClaimAssessor assessor;

    public ClaimAssessmentReceiver(ClaimAssessor assessor) {
        this.assessor = assessor;
    }

    @RunOnVirtualThread
    void onClaimRegistered(@Receives ClaimRegistered event) {
        assessor.assess(event.claimId());
    }
}
