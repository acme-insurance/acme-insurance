package org.acme.redaction;

import java.text.Normalizer;
import java.util.Map;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The redactor with the default term list: French terms, plurals and accented letters. A plain unit test.
 */
class TermRedactionDefaultsTest {

    private final TermRedactionService redactor = new TermRedactionService(new SmallRyeConfigBuilder()
            .withSources(new PropertiesConfigSource(Map.of(), "test", 100))
            .withMapping(RedactionConfig.class)
            .build()
            .getConfigMapping(RedactionConfig.class));

    @Test
    void ac1FrenchHealthTermsAreRedactedAndTheDamageIsKept() {
        String result = redactor.redact("J'ai mal au cou et une blessure à l'épaule, la portière est enfoncée").text();

        assertThat(result).doesNotContain("mal au cou").doesNotContain("blessure").doesNotContain("épaule")
                .contains("la portière est enfoncée");
    }

    @Test
    void ac2PluralsAreRedacted() {
        String result = redactor.redact("Two doctors, fractures, hospitals and bruises").text();

        assertThat(result).doesNotContain("doctors").doesNotContain("fractures").doesNotContain("hospitals")
                .doesNotContain("bruises");
    }

    @Test
    void ac3ATermEndingWithAnAccentedLetterIsRedacted() {
        assertThat(redactor.redact("Le conducteur est blessé.").text()).doesNotContain("blessé");
        assertThat(redactor.redact("Le conducteur est BLESSÉ.").text()).doesNotContain("BLESSÉ");
        assertThat(redactor.redact(Normalizer.normalize("Le conducteur est blessé.", Normalizer.Form.NFD)).text())
                .doesNotContain("bless");
    }

    @Test
    void ac3ATermStartingWithAnAccentedLetterIsRedacted() {
        assertThat(redactor.redact("Mal à l'épaule").text()).doesNotContain("paule");
    }

    @Test
    void ac4ADescriptionWithoutHealthTermIsUnchanged() {
        assertThat(redactor.redact("Hail damaged the roof").text()).isEqualTo("Hail damaged the roof");
        assertThat(redactor.redact("La grêle a abîmé le toit").text()).isEqualTo("La grêle a abîmé le toit");
    }
}
