package org.acme.claims.customerview;

import tools.jackson.core.JacksonException;
import java.util.ArrayList;
import java.util.List;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.RetentionRisk;
import org.acme.api.claims.ValueTier;

/**
 * Output guardrail of {@link CustomerViewAgent#assess}: it reprompts the model when the answer has no value tier,
 * no retention risk or no summary. The reprompt names the missing fields. The number of reprompts is bounded by
 * {@code quarkus.langchain4j.guardrails.max-retries}.
 */
@ApplicationScoped
public class CustomerAssessmentGuardrail implements OutputGuardrail {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * Creates the guardrail.
     *
     * @param mapper the project JSON mapper
     */
    public CustomerAssessmentGuardrail(ObjectMapper mapper) {
        // not wired yet
    }

    @Override
    public OutputGuardrailResult validate(AiMessage message) {
        String text = message.text();
        JsonNode answer;
        try {
            answer = text == null ? null : MAPPER.readTree(text);
        } catch (JacksonException e) {
            answer = null;
        }
        if (answer == null || !answer.isObject()) {
            return repromptFor("The answer is not a JSON object", "valueTier, retentionRisk, summary");
        }
        List<String> missing = new ArrayList<>();
        if (!isOneOf(answer.get("valueTier"), ValueTier.values())) {
            missing.add("valueTier");
        }
        if (!isOneOf(answer.get("retentionRisk"), RetentionRisk.values())) {
            missing.add("retentionRisk");
        }
        JsonNode summary = answer.get("summary");
        if (summary == null || !summary.isTextual() || summary.asText().isBlank()) {
            missing.add("summary");
        }
        if (missing.isEmpty()) {
            return success();
        }
        return repromptFor("The answer is incomplete", String.join(", ", missing));
    }

    private OutputGuardrailResult repromptFor(String message, String fields) {
        return reprompt(message, "The previous answer is missing or has an invalid value for: " + fields
                + ". Answer again with the value tier, the retention risk and a short summary.");
    }

    private static boolean isOneOf(JsonNode node, Enum<?>[] values) {
        if (node == null || !node.isTextual()) {
            return false;
        }
        for (Enum<?> value : values) {
            if (value.name().equals(node.asText())) {
                return true;
            }
        }
        return false;
    }
}
