package org.acme.redaction;

import java.text.Normalizer;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reversible redaction of {@link RedactionService}. Plain unit tests: no application start is needed.
 */
class RedactionServiceTest {

    private final RedactionService service = new TermRedactionService(() -> List.of("neck", "hospital", "épaule"));

    @Test
    void ac1EachDistinctWordGetsItsOwnPlaceholderAndUnredactRestoresTheText() {
        String text = "My neck hurt, so the hospital checked my épaule and my neck.";

        RedactedText redacted = service.redact(text);

        assertThat(redacted.text()).isEqualTo("My [redacted-1] hurt, so the [redacted-2] checked my [redacted-3] and my [redacted-1].");
        assertThat(service.unredact(redacted.text(), redacted)).isEqualTo(Normalizer.normalize(text, Normalizer.Form.NFC));
    }

    @Test
    void ac1UnredactGivesTheComposedFormOfADecomposedText() {
        String decomposed = Normalizer.normalize("Mal à l'épaule", Normalizer.Form.NFD);

        RedactedText redacted = service.redact(decomposed);

        assertThat(service.unredact(redacted.text(), redacted)).isEqualTo("Mal à l'épaule");
    }

    @Test
    void ac2PlaceholdersOfAnotherTextAreReplacedAndUnknownOnesStay() {
        RedactedText redacted = service.redact("The neck and the hospital");

        String restored = service.unredact("Garage de l'[redacted-2], [redacted-1] and [redacted-7]", redacted);

        assertThat(restored).isEqualTo("Garage de l'hospital, neck and [redacted-7]");
    }

    @Test
    void ac2AnOriginalWordThatLooksLikeAPlaceholderIsNotReplacedTwice() {
        RedactedText redacted = service.redact("neck and hospital");

        assertThat(service.unredact("[redacted-1][redacted-2]", redacted)).isEqualTo("neckhospital");
    }

    @Test
    void ac3AnExistingPlaceholderIsKeptAndNoWordReusesIt() {
        RedactedText redacted = service.redact("[redacted-1] and my neck");

        assertThat(redacted.text()).isEqualTo("[redacted-1] and my [redacted-2]");
        assertThat(service.unredact("[redacted-1] [redacted-2]", redacted)).isEqualTo("[redacted-1] neck");
    }

    @Test
    void ac3RedactingTwiceGivesTheSameTextAsRedactingOnce() {
        String once = service.redact("my neck and the hospital").text();

        assertThat(service.redact(once).text()).isEqualTo(once);
    }

    @Test
    void ac4ToStringShowsThePlaceholdersAndNeverTheOriginalWords() {
        RedactedText redacted = service.redact("My neck and the hospital");

        assertThat(redacted.toString()).isEqualTo("My [redacted-1] and the [redacted-2]")
                .doesNotContain("neck").doesNotContain("hospital");
    }

    @Test
    void ac5ATextWithoutSensitiveWordIsReturnedAsItIsInComposedAndDecomposedForm() {
        String composed = "La grêle a abîmé le toit";
        String decomposed = Normalizer.normalize(composed, Normalizer.Form.NFD);

        assertThat(service.redact(composed).text()).isEqualTo(composed);
        assertThat(service.redact(decomposed).text()).isEqualTo(decomposed);
    }
}
