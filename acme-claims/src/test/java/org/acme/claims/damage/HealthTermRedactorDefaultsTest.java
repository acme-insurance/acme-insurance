package org.acme.claims.damage;

import java.text.Normalizer;
import java.util.Map;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The redactor with the default term list: French terms, plurals and accented letters. A plain unit test.
 */
class HealthTermRedactorDefaultsTest {

    private final HealthTermRedactor redactor = new HealthTermRedactor(new SmallRyeConfigBuilder()
            .withSources(new PropertiesConfigSource(Map.of(), "test", 100))
            .withMapping(HealthRedactionConfig.class)
            .build()
            .getConfigMapping(HealthRedactionConfig.class));

    @Test
    void ac1FrenchHealthTermsAreRedactedAndTheDamageIsKept() {
        String result = redactor.redact("J'ai mal au cou et une blessure à l'épaule, la portière est enfoncée");

        assertThat(result).doesNotContain("mal au cou").doesNotContain("blessure").doesNotContain("épaule")
                .contains("la portière est enfoncée");
    }

    @Test
    void ac2PluralsAreRedacted() {
        String result = redactor.redact("Two doctors, fractures, hospitals and bruises");

        assertThat(result).doesNotContain("doctors").doesNotContain("fractures").doesNotContain("hospitals")
                .doesNotContain("bruises");
    }

    @Test
    void ac3ATermEndingWithAnAccentedLetterIsRedacted() {
        assertThat(redactor.redact("Le conducteur est blessé.")).doesNotContain("blessé");
        assertThat(redactor.redact("Le conducteur est BLESSÉ.")).doesNotContain("BLESSÉ");
        assertThat(redactor.redact(Normalizer.normalize("Le conducteur est blessé.", Normalizer.Form.NFD)))
                .doesNotContain("bless");
    }

    @Test
    void ac3ATermStartingWithAnAccentedLetterIsRedacted() {
        assertThat(redactor.redact("Mal à l'épaule")).doesNotContain("paule");
    }

    @Test
    void ac4ADescriptionWithoutHealthTermIsUnchanged() {
        assertThat(redactor.redact("Hail damaged the roof")).isEqualTo("Hail damaged the roof");
        assertThat(redactor.redact("La grêle a abîmé le toit")).isEqualTo("La grêle a abîmé le toit");
    }
}
