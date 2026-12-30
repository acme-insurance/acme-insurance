package org.acme.messaging;

import org.apache.kafka.common.header.Headers;

import io.smallrye.common.annotation.Identifier;
import io.smallrye.reactive.messaging.kafka.DeserializationFailureHandler;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Lets an unreadable message reach the consumer with no payload, so that the consumer rejects it and the message
 * goes to the dead-letter topic. The raw bytes stay in the {@code deserialization-failure-data} header.
 */
@ApplicationScoped
@Identifier("unreadable-message")
public class UnreadableMessageHandler implements DeserializationFailureHandler<Object> {

    @Override
    public Object handleDeserializationFailure(String topic, boolean isKey, String deserializer, byte[] data,
            Exception exception, Headers headers) {
        throw new UnsupportedOperationException();
    }
}
