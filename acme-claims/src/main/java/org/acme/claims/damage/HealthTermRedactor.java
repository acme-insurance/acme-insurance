package org.acme.claims.damage;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * Replaces the configured health terms of a text by {@code [redacted]}, as whole words, ignoring case.
 * A term also matches its plural, and the text is compared in composed Unicode form, so accented letters match
 * however they are encoded.
 */
@ApplicationScoped
public class HealthTermRedactor {

    private static final String REDACTED = "[redacted]";

    private final Pattern pattern;

    /**
     * Creates the redactor.
     *
     * @param config the health terms to redact
     */
    @Inject
    public HealthTermRedactor(HealthRedactionConfig config) {
        this.pattern = compile(config.terms());
    }

    /**
     * Redacts a text.
     *
     * @param text the text to redact
     * @return the text, with every health term replaced by {@code [redacted]}
     */
    public String redact(String text) {
        if (pattern == null) {
            return text;
        }
        String composed = Normalizer.normalize(text, Normalizer.Form.NFC);
        return pattern.matcher(composed).replaceAll(Matcher.quoteReplacement(REDACTED));
    }

    private static Pattern compile(List<String> terms) {
        List<String> alternatives = terms.stream().map(String::strip).filter(term -> !term.isEmpty())
                .sorted(Comparator.comparingInt(String::length).reversed()).map(term -> Pattern.quote(Normalizer.normalize(term, Normalizer.Form.NFC))).toList();
        if (alternatives.isEmpty()) {
            return null;
        }
        return Pattern.compile("(?<![\\p{L}\\p{M}\\p{N}])(?:" + String.join("|", alternatives) + ")(?:e?s)?(?![\\p{L}\\p{M}\\p{N}])",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }
}
