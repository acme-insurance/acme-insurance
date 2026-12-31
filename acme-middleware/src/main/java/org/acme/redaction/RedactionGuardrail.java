package org.acme.redaction;

import java.util.stream.Collectors;

import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.guardrail.InputGuardrail;
import dev.langchain4j.guardrail.InputGuardrailResult;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Input guardrail that replaces the sensitive words of the user message by numbered placeholders.
 */
@ApplicationScoped
public class RedactionGuardrail implements InputGuardrail {

    private final RedactionService redaction;

    /**
     * Creates the guardrail.
     *
     * @param redaction hides the sensitive words
     */
    public RedactionGuardrail(RedactionService redaction) {
        this.redaction = redaction;
    }

    @Override
    public InputGuardrailResult validate(UserMessage message) {
        String text = message.contents().stream().filter(TextContent.class::isInstance).map(TextContent.class::cast)
                .map(TextContent::text).collect(Collectors.joining("\n"));
        String redacted = redaction.redact(text).text();
        return redacted.equals(text) ? success() : successWith(redacted);
    }
}
