package org.acme.claims.trace;

import java.util.Optional;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;

/**
 * Connects the trace of a decision to the trace of the assessment that made the proposal (ADR 0016), with a span
 * link. The traces stay apart: the decision can come hours after the assessment.
 */
public final class ProposalTrace {

    private ProposalTrace() {
    }

    /**
     * Reads the current span as a {@code traceparent}, to store with the proposal.
     *
     * @return the {@code traceparent}, or {@code null} when no span is active
     */
    public static String current() {
        SpanContext current = Span.current().getSpanContext();
        if (!current.isValid()) {
            return null;
        }
        return "00-" + current.getTraceId() + "-" + current.getSpanId() + "-" + current.getTraceFlags().asHex();
    }

    /**
     * Adds a link to the stored trace on the current span. Does nothing when there is no stored trace or it cannot be
     * read.
     *
     * @param traceparent the stored {@code traceparent}, may be {@code null}
     */
    public static void linkCurrentSpanTo(String traceparent) {
        parse(traceparent).ifPresent(Span.current()::addLink);
    }

    private static Optional<SpanContext> parse(String traceparent) {
        if (traceparent == null) {
            return Optional.empty();
        }
        String[] parts = traceparent.split("-");
        if (parts.length != 4) {
            return Optional.empty();
        }
        SpanContext context = SpanContext.create(parts[1], parts[2], TraceFlags.fromHex(parts[3], 0),
                TraceState.getDefault());
        return context.isValid() ? Optional.of(context) : Optional.empty();
    }
}
