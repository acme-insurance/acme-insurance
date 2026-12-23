package org.acme.claims.damage;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import jakarta.enterprise.context.ApplicationScoped;
import tools.jackson.databind.ObjectMapper;

/**
 * Output guardrail of {@link DamageAgent}: it asks the model again when the answer is not valid JSON, or has no valid
 * damage type, no valid severity or no rationale. The reprompt names what is missing.
 */
@ApplicationScoped
public class DamageAnswerGuardrail implements OutputGuardrail {

    /**
     * Creates the guardrail.
     *
     * @param mapper the project JSON mapper
     */
    public DamageAnswerGuardrail(ObjectMapper mapper) {
    }

    @Override
    public OutputGuardrailResult validate(AiMessage answer) {
        throw new UnsupportedOperationException();
    }
}
