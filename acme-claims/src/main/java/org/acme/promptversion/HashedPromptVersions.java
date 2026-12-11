package org.acme.promptversion;

import jakarta.enterprise.context.ApplicationScoped;

/**
 * Prompt versions computed as a SHA-256 hash of the message templates.
 */
@ApplicationScoped
public class HashedPromptVersions implements PromptVersions {

    @Override
    public String of(Class<?> agent) {
        throw new UnsupportedOperationException("not implemented");
    }
}
