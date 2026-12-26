package org.acme.guardrail;

import java.lang.reflect.Type;
import java.util.Set;
import java.util.TreeSet;

import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrailRequest;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import tools.jackson.core.JacksonException;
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
        Type type = request.requestParams().invocationContext().methodReturnType();
        Object answer;
        try {
            answer = mapper.readValue(stripCodeFence(request.responseFromLLM().aiMessage().text()),
                    mapper.constructType(type));
        } catch (JacksonException e) {
            return reprompt("The answer is not valid JSON",
                    "The answer is not valid JSON. Answer again with only a JSON object.");
        }
        if (answer == null) {
            return reprompt("The answer is empty", "The answer is empty. Answer again with a JSON object.");
        }
        Set<ConstraintViolation<Object>> violations = validator.validate(answer);
        if (!violations.isEmpty()) {
            Set<String> fields = new TreeSet<>();
            violations.forEach(violation -> fields.add(violation.getPropertyPath().toString()));
            String names = String.join(", ", fields);
            return reprompt("The answer breaks the constraints of: " + names,
                    "These fields are invalid: " + names + ". Answer again with only a JSON object with valid values "
                            + "for them.");
        }
        return successWithResult(answer);
    }

    private static String stripCodeFence(String text) {
        String trimmed = text == null ? "" : text.strip();
        if (trimmed.startsWith("```")) {
            int firstLine = trimmed.indexOf('\n');
            int end = trimmed.lastIndexOf("```");
            if (firstLine > 0 && end > firstLine) {
                return trimmed.substring(firstLine + 1, end).strip();
            }
        }
        return trimmed;
    }
}
