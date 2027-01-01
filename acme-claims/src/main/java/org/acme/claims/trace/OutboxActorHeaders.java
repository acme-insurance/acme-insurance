package org.acme.claims.trace;

import java.util.Map;

import org.acme.identity.CurrentActor;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.eclipse.microprofile.reactive.messaging.Metadata;

import io.quarkiverse.messaging.outbox.spi.OutboxMetadataConverter;
import io.quarkiverse.messaging.outbox.spi.OutboxRecord;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Writes who an event is for and which application produced it in the headers of the Kafka message (ADR 0019).
 */
@ApplicationScoped
public class OutboxActorHeaders implements OutboxMetadataConverter {

    private final CurrentActor actor;

    OutboxActorHeaders(CurrentActor actor) {
        this.actor = actor;
    }

    @Override
    public Map<String, Object> extract(Message<?> message) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Metadata restore(OutboxRecord record) {
        throw new UnsupportedOperationException();
    }
}
