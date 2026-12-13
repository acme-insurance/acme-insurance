package org.acme.claims.damage;

import java.util.stream.Collectors;

import dev.langchain4j.data.message.TextContent;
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

    private final HealthTermRedactor redactor;

    /**
     * Creates the guardrail.
     *
     * @param redactor redacts the health terms
     */
    @Inject
    public HealthTermGuardrail(HealthTermRedactor redactor) {
        this.redactor = redactor;
    }

    @Override
    public InputGuardrailResult validate(UserMessage message) {
        String text = message.contents().stream().filter(TextContent.class::isInstance).map(TextContent.class::cast)
                .map(TextContent::text).collect(Collectors.joining("\n"));
        String redacted = redactor.redact(text);
        return redacted.equals(text) ? success() : successWith(redacted);
    }
}
