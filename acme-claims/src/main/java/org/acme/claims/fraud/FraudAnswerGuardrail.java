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
        FraudAssessment assessment;
        try {
            assessment = mapper.readValue(stripCodeFence(answer.text()), FraudAssessment.class);
        } catch (JacksonException e) {
            return reprompt("The answer is not valid JSON for a fraud assessment",
                    "Answer again with only a JSON object with a valid \"level\", a \"signals\" list and a "
                            + "non-blank \"rationale\".");
        }
        if (assessment == null || assessment.level() == null) {
            return reprompt("The answer has no level",
                    "The \"level\" is missing. Answer again with the \"level\", the \"signals\" and the "
                            + "\"rationale\" as a JSON object.");
        }
        if (assessment.rationale() == null || assessment.rationale().isBlank()) {
            return reprompt("The answer has no rationale",
                    "The \"rationale\" is missing or blank. Answer again with the \"level\", the \"signals\" and "
                            + "a non-blank \"rationale\" as a JSON object.");
        }
        return successWithResult(assessment);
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
