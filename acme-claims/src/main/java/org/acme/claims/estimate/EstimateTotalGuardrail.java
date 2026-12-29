package org.acme.claims.estimate;

import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrailRequest;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import jakarta.enterprise.context.ApplicationScoped;
import tools.jackson.databind.ObjectMapper;

/**
 * Output guardrail of {@link EstimateAgent}: it asks the model again when the total of the answer is not written in
 * the estimate text of the request.
 */
@ApplicationScoped
public class EstimateTotalGuardrail implements OutputGuardrail {

    private final ObjectMapper mapper;

    /**
     * Creates the guardrail.
     *
     * @param mapper the project JSON mapper
     */
    public EstimateTotalGuardrail(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public OutputGuardrailResult validate(OutputGuardrailRequest request) {
        throw new UnsupportedOperationException();
    }
}
