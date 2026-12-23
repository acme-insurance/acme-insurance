package org.acme.claims.damage;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import jakarta.enterprise.context.ApplicationScoped;
import tools.jackson.databind.ObjectMapper;

/**
 * Output guardrail of {@link DamageAgent}: it parses the raw answer into a {@link DamageAssessment} and asks the model
 * again when the answer is not valid JSON, is wrapped in the structure of the JSON schema, or has no valid
 * {@code damageType}, {@code severity}, {@code consistentWithDescription} or {@code rationale}.
 */
@ApplicationScoped
public class DamageAnswerGuardrail implements OutputGuardrail {

    private final ObjectMapper mapper;

    /**
     * Creates the guardrail.
     *
     * @param mapper the JSON mapper used to parse the answer
     */
    public DamageAnswerGuardrail(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public OutputGuardrailResult validate(AiMessage answer) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
