package org.acme.claims.damage;

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.guardrail.InputGuardrail;
import dev.langchain4j.guardrail.InputGuardrailResult;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * Input guardrail of {@link DamageAgent}: it replaces the configured health terms by {@code [redacted]}.
 */
@ApplicationScoped
public class HealthTermGuardrail implements InputGuardrail {

    /**
     * Creates the guardrail.
     *
     * @param config the health terms to redact
     */
    @Inject
    public HealthTermGuardrail(HealthRedactionConfig config) {
        throw new UnsupportedOperationException();
    }

    @Override
    public InputGuardrailResult validate(UserMessage message) {
        throw new UnsupportedOperationException();
    }
}
