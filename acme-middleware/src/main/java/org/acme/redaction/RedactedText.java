package org.acme.redaction;

import java.util.Map;

/**
 * A text in which sensitive words are replaced by numbered placeholders, with the words that each placeholder hides.
 * The words live only in this object. {@link #toString()} shows the placeholders and never the words.
 *
 * @param text the text with the placeholders
 * @param originals the hidden word of each placeholder, by placeholder, for example {@code [redacted-1]}
 */
public record RedactedText(String text, Map<String, String> originals) {

    /**
     * Creates the redacted text.
     */
    public RedactedText {
        originals = Map.copyOf(originals);
    }

    /**
     * Shows the text with its placeholders.
     *
     * @return the text, without any original word
     */
    @Override
    public String toString() {
        return text;
    }
}
