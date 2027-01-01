package org.acme.claims.trace;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import java.util.function.Supplier;

import org.acme.identity.CurrentActor;
import org.apache.kafka.common.header.Header;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.junit.jupiter.api.Test;

import io.quarkiverse.messaging.outbox.spi.OutboxRecord;
import io.smallrye.reactive.messaging.kafka.api.OutgoingKafkaRecordMetadata;

/**
 * The person and the workload are stored with the outbox record and restored when the relay sends it (ADR 0019).
 */
class OutboxActorHeadersTest {

    private record FixedActor(Optional<String> person, String workload) implements CurrentActor {

        @Override
        public <T> T runFor(String person, Supplier<T> task) {
            return task.get();
        }
    }

    private static OutboxRecord stored(OutboxActorHeaders converter) {
        OutboxRecord record = new OutboxRecord();
        record.setHeaders(converter.extract(Message.of("payload")));
        return record;
    }

    private static String header(OutboxActorHeaders converter, OutboxRecord record, String name) {
        OutgoingKafkaRecordMetadata<?> metadata = converter.restore(record)
                .get(OutgoingKafkaRecordMetadata.class).orElseThrow();
        Header header = metadata.getHeaders().lastHeader(name);
        return header == null ? null : new String(header.value(), java.nio.charset.StandardCharsets.UTF_8);
    }

    @Test
    void ac1ThePersonAndTheWorkloadBecomeKafkaHeaders() {
        OutboxActorHeaders converter = new OutboxActorHeaders(new FixedActor(Optional.of("dupont"), "acme-claims"));

        OutboxRecord record = stored(converter);

        assertThat(header(converter, record, "acme-on-behalf-of")).isEqualTo("dupont");
        assertThat(header(converter, record, "acme-workload")).isEqualTo("acme-claims");
    }

    @Test
    void ac2WithoutPersonOnlyTheWorkloadIsWritten() {
        OutboxActorHeaders converter = new OutboxActorHeaders(new FixedActor(Optional.empty(), "acme-claims"));

        OutboxRecord record = stored(converter);

        assertThat(header(converter, record, "acme-workload")).isEqualTo("acme-claims");
        assertThat(header(converter, record, "acme-on-behalf-of")).isNull();
    }

    @Test
    void ac3TheHeadersComeFromTheStoredRecordNotFromTheThreadThatSendsIt() {
        OutboxRecord record = stored(
                new OutboxActorHeaders(new FixedActor(Optional.of("dupont"), "acme-claims")));

        // The relay sends later, with nobody signed in: the restoring converter knows no person.
        OutboxActorHeaders relay = new OutboxActorHeaders(new FixedActor(Optional.empty(), "other"));

        assertThat(header(relay, record, "acme-on-behalf-of")).isEqualTo("dupont");
        assertThat(header(relay, record, "acme-workload")).isEqualTo("acme-claims");
    }
}
