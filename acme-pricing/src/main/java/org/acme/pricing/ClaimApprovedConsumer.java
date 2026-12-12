package org.acme.pricing;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.eclipse.microprofile.reactive.messaging.Incoming;

import jakarta.enterprise.context.ApplicationScoped;

/**
 * Stores one loss for each {@code claim-approved} message.
 */
@ApplicationScoped
public class ClaimApprovedConsumer {

    /**
     * Consumes one message.
     *
     * @param record the Kafka record
     */
    @Incoming("claim-approved")
    public void consume(ConsumerRecord<String, String> record) {
        throw new UnsupportedOperationException();
    }
}
