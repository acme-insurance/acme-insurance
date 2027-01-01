package org.acme.redaction;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;

/**
 * {@link RedactionService} that hides the configured terms, as whole words, ignoring case. A term also matches its
 * plural, and the text is compared in composed Unicode form, so accented letters match however they are encoded. An
 * apostrophe in a term matches both the straight and the curly apostrophe. Each distinct word, as written in the text,
 * gets its own placeholder.
 */
@ApplicationScoped
public class TermRedactionService implements RedactionService {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\[redacted-\\d+]");

    private final Pattern pattern;

    /**
     * Creates the service.
     *
     * @param config the terms to redact
     */
    public TermRedactionService(RedactionConfig config) {
        this.pattern = compile(config.terms());
    }

    @Override
    public RedactedText redact(String text) {
        if (pattern == null) {
            return new RedactedText(text, Map.of());
        }
        String composed = Normalizer.normalize(text, Normalizer.Form.NFC);
        Matcher matcher = pattern.matcher(composed);
        if (!matcher.find()) {
            return new RedactedText(text, Map.of());
        }
        Set<String> taken = new HashSet<>();
        Matcher existing = PLACEHOLDER.matcher(composed);
        while (existing.find()) {
            taken.add(existing.group());
        }
        Map<String, String> placeholderOfWord = new LinkedHashMap<>();
        Map<String, String> originals = new LinkedHashMap<>();
        int[] counter = {0};
        matcher.reset();
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String placeholder = placeholderOfWord.computeIfAbsent(matcher.group(), word -> {
                String candidate;
                do {
                    candidate = "[redacted-" + ++counter[0] + "]";
                } while (taken.contains(candidate));
                originals.put(candidate, word);
                return candidate;
            });
            matcher.appendReplacement(result, Matcher.quoteReplacement(placeholder));
        }
        matcher.appendTail(result);
        return new RedactedText(result.toString(), originals);
    }

    @Override
    public String unredact(String text, RedactedText source) {
        String composed = Normalizer.normalize(text, Normalizer.Form.NFC);
        Matcher matcher = PLACEHOLDER.matcher(composed);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String original = source.originals().get(matcher.group());
            matcher.appendReplacement(result, Matcher.quoteReplacement(original == null ? matcher.group() : original));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static String quote(String term) {
        return Arrays.stream(term.split("['’]", -1)).map(Pattern::quote).collect(Collectors.joining("['’]"));
    }

    private static Pattern compile(List<String> terms) {
        List<String> alternatives = terms.stream().map(String::strip).filter(term -> !term.isEmpty())
                .sorted(Comparator.comparingInt(String::length).reversed())
                .map(term -> quote(Normalizer.normalize(term, Normalizer.Form.NFC))).toList();
        if (alternatives.isEmpty()) {
            return null;
        }
        return Pattern.compile("(?<![\\p{L}\\p{M}\\p{N}])(?:" + String.join("|", alternatives) + ")(?:e?s)?(?![\\p{L}\\p{M}\\p{N}])",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }
}
