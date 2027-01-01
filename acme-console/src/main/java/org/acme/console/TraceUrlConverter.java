package org.acme.console;

import org.eclipse.microprofile.config.spi.Converter;

/**
 * Reads {@code acme.console.trace-url} and rejects a value that has no {@code {traceId}} placeholder.
 */
public class TraceUrlConverter implements Converter<String> {

    private static final String PLACEHOLDER = "{traceId}";

    @Override
    public String convert(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (!value.contains(PLACEHOLDER)) {
            throw new IllegalArgumentException("acme.console.trace-url must contain the " + PLACEHOLDER + " placeholder");
        }
        return value;
    }
}
