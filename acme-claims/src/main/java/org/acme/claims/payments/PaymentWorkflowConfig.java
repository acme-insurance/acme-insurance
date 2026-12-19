package org.acme.claims.payments;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

import java.time.Duration;

/**
 * Settings of the payment workflow.
 */
@ConfigMapping(prefix = "acme.claims.payments")
public interface PaymentWorkflowConfig {

    /**
     * How long {@code ClaimPaymentWorkflow#run} waits for an instance to end or to start waiting for a corrected IBAN.
     * When the time passes, {@code run} throws and the Kafka message goes to the dead-letter topic.
     */
    @WithDefault("5m")
    Duration settleTimeout();

    /**
     * How long {@code ClaimPaymentWorkflow#run} waits for the instance of a rejected payment to register its listener
     * of the corrected IBAN. When the time passes, {@code run} throws {@link IllegalStateException}.
     */
    @WithDefault("10s")
    Duration listenerTimeout();

    /**
     * The pause between two probe events that {@code ClaimPaymentWorkflow#run} sends while it waits for the listener.
     */
    @WithDefault("5ms")
    Duration probeInterval();
}
