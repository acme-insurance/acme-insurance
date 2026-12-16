package org.acme.claims.payments;

import io.quarkus.signals.Receives;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Hands every {@link IbanCorrected} signal to the payment workflow, which wakes the instance of the claim.
 */
@ApplicationScoped
public class IbanCorrectionReceiver {

    private final ClaimPaymentWorkflow workflow;

    public IbanCorrectionReceiver(ClaimPaymentWorkflow workflow) {
        this.workflow = workflow;
    }

    void onIbanCorrected(@Receives IbanCorrected event) {
        workflow.deliver(event);
    }
}
