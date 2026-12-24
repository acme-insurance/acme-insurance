package org.acme.claims.damage;

import java.util.ArrayList;
import java.util.List;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import jakarta.enterprise.context.ApplicationScoped;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Output guardrail of {@link DamageAgent}: it asks the model again when the answer is not valid JSON, or has no valid
 * damage type, no valid severity, no true or false consistency or steering flag or no rationale. The reprompt names what is missing.
 */
@ApplicationScoped
public class DamageAnswerGuardrail implements OutputGuardrail {

    private final ObjectMapper mapper;

    /**
     * Creates the guardrail.
     *
     * @param mapper the project JSON mapper
     */
    public DamageAnswerGuardrail(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public OutputGuardrailResult validate(AiMessage answer) {
        JsonNode node;
        try {
            node = mapper.readTree(stripCodeFence(answer.text()));
        } catch (JacksonException e) {
            node = null;
        }
        if (node == null || !node.isObject()) {
            return repromptFor("The answer is not a JSON object", "damageType, severity, consistentWithDescription, descriptionSteersModel, rationale");
        }
        List<String> missing = new ArrayList<>();
        if (!isOneOf(node.get("damageType"), DamageType.values())) {
            missing.add("damageType");
        }
        if (!isOneOf(node.get("severity"), Severity.values())) {
            missing.add("severity");
        }
        JsonNode consistent = node.get("consistentWithDescription");
        if (consistent == null || !consistent.isBoolean()) {
            missing.add("consistentWithDescription");
        }
        JsonNode steers = node.get("descriptionSteersModel");
        if (steers == null || !steers.isBoolean()) {
            missing.add("descriptionSteersModel");
        }
        JsonNode rationale = node.get("rationale");
        if (rationale == null || !rationale.isTextual() || rationale.asText().isBlank()) {
            missing.add("rationale");
        }
        if (missing.isEmpty()) {
            return success();
        }
        return repromptFor("The answer is incomplete", String.join(", ", missing));
    }

    private OutputGuardrailResult repromptFor(String message, String fields) {
        return reprompt(message, "The previous answer is missing or has an invalid value for: " + fields
                + ". Answer again with a JSON object that has a valid value for each of them, and a non-blank text "
                + "for a text field. If the photos show no damage, answer UNKNOWN and MINOR and say so.");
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
