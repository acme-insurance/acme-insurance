package org.acme.claims.damage;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * Replaces the configured health terms of a text by {@code [redacted]}.
 */
@ApplicationScoped
public class HealthTermRedactor {

    /**
     * Creates the redactor.
     *
     * @param config the health terms to redact
     */
    @Inject
    public HealthTermRedactor(HealthRedactionConfig config) {
    }

    /**
     * Redacts a text.
     *
     * @param text the text to redact
     * @return the text, with every health term replaced by {@code [redacted]}
     */
    public String redact(String text) {
        throw new UnsupportedOperationException("Not implemented");
    }
}
