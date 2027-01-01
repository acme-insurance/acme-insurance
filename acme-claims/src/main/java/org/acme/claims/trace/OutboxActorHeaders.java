package org.acme.claims.trace;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import org.acme.identity.CurrentActor;
import org.apache.kafka.common.header.Header;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.eclipse.microprofile.reactive.messaging.Metadata;

import io.quarkiverse.messaging.outbox.spi.OutboxMetadataConverter;
import io.quarkiverse.messaging.outbox.spi.OutboxRecord;
import io.smallrye.reactive.messaging.kafka.api.OutgoingKafkaRecordMetadata;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Writes who an event is for and which application produced it in the headers of the Kafka message (ADR 0019).
 * <p>
 * The headers are stored with the outbox record, in the business transaction, so they survive a Kafka outage. They go
 * in the {@code kafka.headers} entry of the record, which the Kafka converter of {@code quarkus-messaging-outbox}
 * turns into the headers of the message when the relay sends it. The outbox keeps one Kafka metadata object per
 * message, so this converter adds to that entry instead of restoring metadata of its own.
 */
@ApplicationScoped
public class OutboxActorHeaders implements OutboxMetadataConverter {

    static final String ON_BEHALF_OF = "acme-on-behalf-of";
    static final String WORKLOAD = "acme-workload";
    private static final String KAFKA_HEADERS = "kafka.headers";

    private final CurrentActor actor;

    OutboxActorHeaders(CurrentActor actor) {
        this.actor = actor;
    }

    @Override
    public Map<String, Object> extract(Message<?> message) {
        Map<String, Object> headers = new LinkedHashMap<>();
        message.getMetadata(OutgoingKafkaRecordMetadata.class).map(OutgoingKafkaRecordMetadata::getHeaders)
                .ifPresent(existing -> {
                    for (Header header : existing) {
                        headers.put(header.key(), Base64.getEncoder().encodeToString(header.value()));
                    }
                });
        actor.person().ifPresent(person -> headers.put(ON_BEHALF_OF, encode(person)));
        headers.put(WORKLOAD, encode(actor.workload()));
        return Map.of(KAFKA_HEADERS, headers);
    }

    @Override
    public Metadata restore(OutboxRecord record) {
        return Metadata.empty();
    }

    private static String encode(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
