package org.acme.claims.damage;

import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.guardrail.InputGuardrail;
import dev.langchain4j.guardrail.InputGuardrailResult;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * Input guardrail of {@link DamageAgent}: it replaces the configured health terms by {@code [redacted]}.
 */
@ApplicationScoped
public class HealthTermGuardrail implements InputGuardrail {

    private static final String REDACTED = "[redacted]";

    private final Pattern pattern;

    /**
     * Creates the guardrail.
     *
     * @param config the health terms to redact
     */
    @Inject
    public HealthTermGuardrail(HealthRedactionConfig config) {
        this.pattern = compile(config.terms());
    }

    @Override
    public InputGuardrailResult validate(UserMessage message) {
        if (pattern == null) {
            return success();
        }
        String text = message.contents().stream().filter(TextContent.class::isInstance).map(TextContent.class::cast)
                .map(TextContent::text).collect(Collectors.joining("\n"));
        String redacted = pattern.matcher(text).replaceAll(Matcher.quoteReplacement(REDACTED));
        return redacted.equals(text) ? success() : successWith(redacted);
    }

    private static Pattern compile(List<String> terms) {
        List<String> alternatives = terms.stream().map(String::strip).filter(term -> !term.isEmpty())
                .sorted(Comparator.comparingInt(String::length).reversed()).map(Pattern::quote).toList();
        if (alternatives.isEmpty()) {
            return null;
        }
        return Pattern.compile("(?<![\\p{L}\\p{N}])(?:" + String.join("|", alternatives) + ")(?![\\p{L}\\p{N}])",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }
}
