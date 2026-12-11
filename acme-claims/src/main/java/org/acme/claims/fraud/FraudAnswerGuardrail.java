package org.acme.claims.fraud;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Output guardrail of {@link FraudAgent}: it parses the raw answer into a {@link FraudAssessment} and asks the model
 * again when the answer is not valid JSON, or when the level or the rationale is missing.
 */
@ApplicationScoped
public class FraudAnswerGuardrail implements OutputGuardrail {

    private final ObjectMapper mapper;

    /**
     * Creates the guardrail.
     *
     * @param mapper the JSON mapper used to parse the answer
     */
    @Inject
    public FraudAnswerGuardrail(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public OutputGuardrailResult validate(AiMessage answer) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
