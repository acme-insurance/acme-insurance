package org.acme.claims.estimate;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrailRequest;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import jakarta.enterprise.context.ApplicationScoped;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Output guardrail of {@link EstimateAgent}: it asks the model again when the total of the answer is not written in
 * the estimate text of the request.
 */
@ApplicationScoped
public class EstimateTotalGuardrail implements OutputGuardrail {

    /**
     * An amount as a garage writes it: groups of three digits split by a comma, a dot or a space, then up to two
     * decimals after a comma or a dot.
     */
    private static final Pattern AMOUNT = Pattern
            .compile("(\\d+(?:[., \u00a0\u202f]\\d{3}(?!\\d))*)(?:[.,](\\d{1,2})(?!\\d))?");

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
        BigDecimal total = total(request.responseFromLLM().aiMessage().text());
        Object text = request.requestParams().variables().get("estimateText");
        if (total == null || text == null || isWritten(total, text.toString())) {
            return success();
        }
        return reprompt("The total is not in the estimate",
                "The total of the previous answer is not in the estimate. Answer again with the total that is "
                        + "written in the estimate.");
    }

    private BigDecimal total(String answer) {
        try {
            JsonNode node = mapper.readTree(stripCodeFence(answer)).get("total");
            return node != null && node.isNumber() ? node.decimalValue() : null;
        } catch (JacksonException e) {
            return null;
        }
    }

    private static boolean isWritten(BigDecimal total, String estimateText) {
        Matcher matcher = AMOUNT.matcher(estimateText);
        while (matcher.find()) {
            String digits = matcher.group(1).replaceAll("[^0-9]", "");
            BigDecimal amount = new BigDecimal(matcher.group(2) == null ? digits : digits + "." + matcher.group(2));
            if (amount.compareTo(total) == 0) {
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
