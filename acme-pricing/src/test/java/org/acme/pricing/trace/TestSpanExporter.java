package org.acme.pricing.trace;

import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;

/**
 * Keeps the finished spans in memory, so tests can read them. It is the span exporter of the test application.
 */
public class TestSpanExporter {

    /**
     * Creates the exporter the OpenTelemetry extension uses in tests ({@code quarkus.otel.traces.exporter=cdi}).
     *
     * @return the in-memory exporter
     */
    @Produces
    @ApplicationScoped
    InMemorySpanExporter exporter() {
        return InMemorySpanExporter.create();
    }
}
