package org.acme.claims.policy;

import io.smallrye.common.annotation.Identifier;
import io.smallrye.reactive.messaging.kafka.DeserializationFailureHandler;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.kafka.common.header.Headers;
import org.jboss.logging.Logger;

/**
 * Lets an unreadable Policy change event reach the consumer with no value, so that the consumer rejects it and the
 * event goes to the dead-letter topic. It logs the topic and the type of the failure, never the value or the
 * exception message: the events hold personal data.
 */
@ApplicationScoped
@Identifier("unreadable-policy-change")
public class UnreadablePolicyChangeHandler implements DeserializationFailureHandler<Object> {

    private static final Logger LOG = Logger.getLogger(UnreadablePolicyChangeHandler.class);

    @Override
    public Object handleDeserializationFailure(String topic, boolean isKey, String deserializer, byte[] data,
            Exception exception, Headers headers) {
        LOG.errorf("Unreadable policy change event on %s (%s), sent to the dead-letter topic", topic,
                exception.getClass().getSimpleName());
        return null;
    }
}
