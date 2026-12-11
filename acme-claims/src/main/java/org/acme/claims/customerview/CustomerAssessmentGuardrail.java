package org.acme.claims.customerview;

import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrailRequest;
import dev.langchain4j.guardrail.OutputGuardrailResult;

/**
 * Output guardrail of {@link CustomerViewAiService#assess}: it reprompts the model when the answer has no value tier,
 * no retention risk or no summary.
 */
public class CustomerAssessmentGuardrail implements OutputGuardrail {

    @Override
    public OutputGuardrailResult validate(OutputGuardrailRequest request) {
        throw new UnsupportedOperationException("not implemented yet");
    }
}
