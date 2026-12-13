package org.acme.claims.payments;

import io.smallrye.common.annotation.Identifier;
import io.smallrye.reactive.messaging.kafka.DeserializationFailureHandler;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.kafka.common.header.Headers;

/**
 * Lets an unreadable message reach the consumer with no payload, so that the consumer rejects it and the message goes
 * to the dead-letter topic.
 */
@ApplicationScoped
@Identifier("unreadable-claim-approved")
public class UnreadableClaimApprovedHandler implements DeserializationFailureHandler<Object> {

    @Override
    public Object handleDeserializationFailure(String topic, boolean isKey, String deserializer, byte[] data,
            Exception exception, Headers headers) {
        return null;
    }
}
