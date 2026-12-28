package org.acme.claims.policy;

import io.smallrye.common.annotation.RunOnVirtualThread;
import io.smallrye.reactive.messaging.kafka.api.IncomingKafkaRecordMetadata;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.policy.CoverageRecord;
import org.acme.api.policy.CustomerRecord;
import org.acme.api.policy.PolicyRecord;
import org.eclipse.microprofile.reactive.messaging.Acknowledgment;
import org.eclipse.microprofile.reactive.messaging.Incoming;

/**
 * Keeps the read tables of the customer, policy and coverage topics (ADR 0013). Each method receives the typed event
 * and the Kafka metadata, and runs on a virtual thread. Returning acknowledges the event, which is applied or changed
 * nothing because its position is not newer. Throwing sends the event to the dead-letter topic of the channel (see
 * {@code application.properties}). The channels are ordered by partition, so a partition handles one event at a time.
 */
@ApplicationScoped
public class PolicyTopicConsumers {

    private final PolicyChanges changes;

    public PolicyTopicConsumers(PolicyChanges changes) {
        this.changes = changes;
    }

    /**
     * Applies a customer change event.
     *
     * @param event the event, {@code null} when the value could not be read
     * @param kafka the Kafka metadata, which holds the key
     */
    @Incoming("policy-customers")
    @Acknowledgment(Acknowledgment.Strategy.POST_PROCESSING)
    @RunOnVirtualThread
    public void onCustomer(CustomerRecord event, IncomingKafkaRecordMetadata<String, ?> kafka) {
        changes.applyCustomer(kafka.getKey(), event);
    }

    /**
     * Applies a policy change event.
     *
     * @param event the event, {@code null} when the value could not be read
     * @param kafka the Kafka metadata, which holds the key
     */
    @Incoming("policy-policies")
    @Acknowledgment(Acknowledgment.Strategy.POST_PROCESSING)
    @RunOnVirtualThread
    public void onPolicy(PolicyRecord event, IncomingKafkaRecordMetadata<String, ?> kafka) {
        changes.applyPolicy(kafka.getKey(), event);
    }

    /**
     * Applies a coverage change event.
     *
     * @param event the event, {@code null} when the value could not be read
     * @param kafka the Kafka metadata, which holds the key
     */
    @Incoming("policy-coverages")
    @Acknowledgment(Acknowledgment.Strategy.POST_PROCESSING)
    @RunOnVirtualThread
    public void onCoverage(CoverageRecord event, IncomingKafkaRecordMetadata<String, ?> kafka) {
        changes.applyCoverage(kafka.getKey(), event);
    }
}
