package org.acme.redaction;

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.guardrail.InputGuardrail;
import dev.langchain4j.guardrail.InputGuardrailResult;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Input guardrail that replaces the sensitive words of the user message by placeholders.
 */
@ApplicationScoped
public class RedactionGuardrail implements InputGuardrail {

    /**
     * Creates the guardrail.
     *
     * @param redaction hides the sensitive words
     */
    public RedactionGuardrail(RedactionService redaction) {
    }

    @Override
    public InputGuardrailResult validate(UserMessage message) {
        throw new UnsupportedOperationException();
    }
}
