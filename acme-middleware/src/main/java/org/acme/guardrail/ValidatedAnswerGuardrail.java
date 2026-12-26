package org.acme.guardrail;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrailRequest;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.validation.Validator;
import tools.jackson.databind.ObjectMapper;

/**
 * Output guardrail that reads an answer into the return type of the AI Service method and applies the Bean
 * Validation constraints of that record. It asks the model again, naming the invalid fields.
 */
@ApplicationScoped
public class ValidatedAnswerGuardrail implements OutputGuardrail {

    private final ObjectMapper mapper;

    private final Validator validator;

    /**
     * Creates the guardrail.
     *
     * @param mapper the JSON mapper used to read the answer
     * @param validator the Bean Validation validator
     */
    public ValidatedAnswerGuardrail(ObjectMapper mapper, Validator validator) {
        this.mapper = mapper;
        this.validator = validator;
    }

    @Override
    public OutputGuardrailResult validate(OutputGuardrailRequest request) {
        throw new UnsupportedOperationException();
    }

    @Override
    public OutputGuardrailResult validate(AiMessage answer) {
        throw new UnsupportedOperationException();
    }
}
