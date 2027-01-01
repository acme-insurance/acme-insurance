package org.acme.claims.trace;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import org.acme.identity.CurrentActor;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.junit.jupiter.api.Test;

import io.quarkiverse.messaging.outbox.spi.OutboxRecord;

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

    private static String header(OutboxRecord record, String name) {
        Map<?, ?> headers = (Map<?, ?>) record.getHeaders().get("kafka.headers");
        Object value = headers.get(name);
        return value == null ? null
                : new String(Base64.getDecoder().decode(value.toString()), StandardCharsets.UTF_8);
    }

    @Test
    void ac1ThePersonAndTheWorkloadBecomeKafkaHeaders() {
        OutboxActorHeaders converter = new OutboxActorHeaders(new FixedActor(Optional.of("dupont"), "acme-claims"));

        OutboxRecord record = stored(converter);

        assertThat(header(record, "acme-on-behalf-of")).isEqualTo("dupont");
        assertThat(header(record, "acme-workload")).isEqualTo("acme-claims");
    }

    @Test
    void ac2WithoutPersonOnlyTheWorkloadIsWritten() {
        OutboxActorHeaders converter = new OutboxActorHeaders(new FixedActor(Optional.empty(), "acme-claims"));

        OutboxRecord record = stored(converter);

        assertThat(header(record, "acme-workload")).isEqualTo("acme-claims");
        assertThat(header(record, "acme-on-behalf-of")).isNull();
    }

    @Test
    void ac3TheHeadersComeFromTheStoredRecordNotFromTheThreadThatSendsIt() {
        OutboxRecord record = stored(
                new OutboxActorHeaders(new FixedActor(Optional.of("dupont"), "acme-claims")));

        // The relay sends later, with nobody signed in: the restoring converter adds nothing to the record.
        new OutboxActorHeaders(new FixedActor(Optional.empty(), "other")).restore(record);

        assertThat(header(record, "acme-on-behalf-of")).isEqualTo("dupont");
        assertThat(header(record, "acme-workload")).isEqualTo("acme-claims");
    }
}
