package org.acme.claims.payments;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.acme.claims.messaging.ConsumerRetryConfig;
import org.eclipse.microprofile.config.Config;

import java.time.Duration;

/**
 * Checks at startup that the Kafka connector waits longer for an acknowledgment on {@code claim-approved-payments}
 * than a payment can take.
 */
@ApplicationScoped
public class PaymentsConsumerLimitCheck {

    /**
     * The setting that holds the limit, in milliseconds.
     */
    static final String LIMIT_SETTING =
            "mp.messaging.incoming.claim-approved-payments.throttled.unprocessed-record-max-age.ms";

    /**
     * The Kafka connector default, used when the setting is missing.
     */
    static final long CONNECTOR_DEFAULT_MS = 60_000;

    private final Config config;
    private final PaymentWorkflowConfig payments;
    private final ConsumerRetryConfig retry;

    public PaymentsConsumerLimitCheck(Config config, PaymentWorkflowConfig payments, ConsumerRetryConfig retry) {
        this.config = config;
        this.payments = payments;
        this.retry = retry;
    }

    void onStart(@Observes StartupEvent event) {
        verify();
    }

    /**
     * Throws when the limit is not above {@code acme.claims.payments.settle-timeout} plus
     * {@code acme.claims.payments.listener-timeout}.
     *
     * @throws IllegalStateException when the limit is too low
     */
    void verify() {
        Duration limit = Duration.ofMillis(
                config.getOptionalValue(LIMIT_SETTING, Long.class).orElse(CONNECTOR_DEFAULT_MS));
        Duration needed = payments.settleTimeout().plus(payments.listenerTimeout())
                .plus(retry.delay().multipliedBy(retry.maxAttempts() - 1L));
        if (limit.compareTo(needed) <= 0) {
            throw new IllegalStateException(LIMIT_SETTING + " (" + limit + ") must be above "
                    + "acme.claims.payments.settle-timeout plus acme.claims.payments.listener-timeout plus the pauses of acme.claims.consumer-retry (" + needed
                    + "): the connector would close the consumer of claim-approved-payments while a payment waits");
        }
    }
}
