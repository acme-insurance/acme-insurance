package org.acme.redaction;

/**
 * Hides sensitive words of a text before it reaches a model or an audit entry, and puts them back afterwards.
 * The service keeps no state: the original words live in the {@link RedactedText} that the caller holds.
 */
public interface RedactionService {

    /**
     * Replaces each distinct sensitive word of a text by its own placeholder, {@code [redacted-1]}, {@code [redacted-2]}.
     * A text without a sensitive word is returned as it is. A placeholder already in the text stays, and no word reuses it.
     *
     * @param text the text to redact
     * @return the text with its placeholders, and the words that they hide
     */
    RedactedText redact(String text);

    /**
     * Puts the original words back in a text that holds placeholders of a redaction. A placeholder that this
     * redaction did not create stays as it is.
     *
     * @param text the text to restore, for example a model answer
     * @param source the redaction that created the placeholders
     * @return the restored text, in composed Unicode form
     */
    String unredact(String text, RedactedText source);
}
