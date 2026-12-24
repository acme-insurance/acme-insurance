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
 * Output guardrail of {@link DamageAgent}: it parses the raw answer into a {@link DamageAssessment} and asks the model
 * again when the answer is not valid JSON, is wrapped in the structure of the JSON schema, or has no valid
 * {@code damageType}, {@code severity}, {@code consistentWithDescription} or {@code rationale}.
 */
@ApplicationScoped
public class DamageAnswerGuardrail implements OutputGuardrail {

    private static final String REPROMPT = "Answer again with only a JSON object with a valid \"damageType\", a "
            + "valid \"severity\", a boolean \"consistentWithDescription\", the \"affectedParts\" list and a "
            + "non-blank \"rationale\". Do not wrap it in a JSON schema.";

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
        JsonNode root;
        try {
            root = mapper.readTree(stripCodeFence(answer.text()));
        } catch (JacksonException e) {
            return reprompt("The answer is not valid JSON for a damage assessment", REPROMPT);
        }
        if (root == null || !root.isObject()) {
            return reprompt("The answer is not a JSON object", REPROMPT);
        }
        DamageType damageType = enumValue(root, "damageType", DamageType.class);
        Severity severity = enumValue(root, "severity", Severity.class);
        JsonNode consistent = root.get("consistentWithDescription");
        JsonNode rationale = root.get("rationale");
        if (damageType == null || severity == null || consistent == null || !consistent.isBoolean()
                || rationale == null || !rationale.isString() || rationale.asString().isBlank()) {
            return reprompt("The answer has no valid damageType, severity, consistentWithDescription or rationale",
                    REPROMPT);
        }
        List<String> parts = new ArrayList<>();
        JsonNode affected = root.get("affectedParts");
        if (affected != null && affected.isArray()) {
            affected.forEach(part -> {
                if (part.isString()) {
                    parts.add(part.asString());
                }
            });
        }
        JsonNode steers = root.get("descriptionSteersModel");
        return successWithResult(new DamageAssessment(damageType, severity, parts, consistent.asBoolean(),
                rationale.asString(), steers != null && steers.isBoolean() ? steers.asBoolean() : null));
    }

    private static <E extends Enum<E>> E enumValue(JsonNode root, String field, Class<E> type) {
        JsonNode node = root.get(field);
        if (node == null || !node.isString()) {
            return null;
        }
        try {
            return Enum.valueOf(type, node.asString());
        } catch (IllegalArgumentException e) {
            return null;
        }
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
