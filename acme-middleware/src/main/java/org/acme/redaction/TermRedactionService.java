package org.acme.redaction;

import jakarta.enterprise.context.ApplicationScoped;

/**
 * {@link RedactionService} that hides the configured terms.
 */
@ApplicationScoped
public class TermRedactionService implements RedactionService {

    /**
     * Creates the service.
     *
     * @param config the terms to redact
     */
    public TermRedactionService(RedactionConfig config) {
    }

    @Override
    public RedactedText redact(String text) {
        throw new UnsupportedOperationException();
    }

    @Override
    public String unredact(String text, RedactedText source) {
        throw new UnsupportedOperationException();
    }
}
