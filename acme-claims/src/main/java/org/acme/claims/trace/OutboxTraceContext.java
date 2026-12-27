package org.acme.claims.trace;

import java.util.Map;

import org.eclipse.microprofile.reactive.messaging.Message;
import org.eclipse.microprofile.reactive.messaging.Metadata;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import io.opentelemetry.context.Context;
import io.quarkiverse.messaging.outbox.spi.OutboxMetadataConverter;
import io.quarkiverse.messaging.outbox.spi.OutboxRecord;
import io.smallrye.reactive.messaging.TracingMetadata;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Makes the Kafka message of an outbox record continue the trace of the request that stored it (ADR 0016).
 * <p>
 * It stores the {@code traceparent} of the current span in the record, like the tracing converter of
 * {@code quarkus-messaging-outbox}, which {@code application.properties} excludes. That converter restores the trace
 * context as the <em>previous</em> context, which the Kafka sender ignores: the message starts a new trace. This one
 * restores it as the <em>current</em> context, which the sender uses as the parent of its span, so the
 * {@code traceparent} header of the message holds the trace id of the request.
 */
@ApplicationScoped
public class OutboxTraceContext implements OutboxMetadataConverter {

    private static final String TRACEPARENT = "traceparent";

    @Override
    public Map<String, Object> extract(Message<?> message) {
        SpanContext current = Span.current().getSpanContext();
        if (!current.isValid()) {
            return Map.of();
        }
        return Map.of(TRACEPARENT,
                "00-" + current.getTraceId() + "-" + current.getSpanId() + "-" + current.getTraceFlags().asHex());
    }

    @Override
    public Metadata restore(OutboxRecord record) {
        if (!(record.getHeaders().get(TRACEPARENT) instanceof String traceparent)) {
            return Metadata.empty();
        }
        String[] parts = traceparent.split("-");
        if (parts.length != 4) {
            return Metadata.empty();
        }
        SpanContext remote = SpanContext.createFromRemoteParent(parts[1], parts[2],
                TraceFlags.fromHex(parts[3], 0), TraceState.getDefault());
        if (!remote.isValid()) {
            return Metadata.empty();
        }
        Context parent = Context.current().with(Span.wrap(remote));
        return Metadata.of(TracingMetadata.with(parent, parent));
    }
}
