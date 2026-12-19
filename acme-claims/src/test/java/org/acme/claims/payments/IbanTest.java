package org.acme.claims.payments;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The three parts of the IBAN check: country, length of the country, mod-97 check digits.
 */
class IbanTest {

    static final String FRENCH_IBAN = "FR7630006000011234567890189";

    @Test
    void aFrenchIbanOf27CharactersIsValid() {
        assertThat(FRENCH_IBAN).hasSize(27);

        assertThat(Iban.parse(FRENCH_IBAN).value()).isEqualTo(FRENCH_IBAN);
    }

    @Test
    void spacesAndLowerCaseAreNormalized() {
        Iban iban = Iban.parse("fr76 3000 6000 0112 3456 7890 189");

        assertThat(iban.value()).isEqualTo(FRENCH_IBAN);
    }

    @Test
    void theLastFourCharactersAreExposed() {
        assertThat(Iban.parse(FRENCH_IBAN).lastFour()).isEqualTo("0189");
    }

    @Test
    void theTextFormDoesNotHoldTheIban() {
        assertThat(Iban.parse(FRENCH_IBAN).toString()).doesNotContain("30006").doesNotContain("0189");
    }

    @Test
    void wrongCheckDigitsAreRejected() {
        assertThatThrownBy(() -> Iban.parse("FR7730006000011234567890189"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aLengthThatIsNotTheOneOfTheCountryIsRejected() {
        assertThatThrownBy(() -> Iban.parse("FR763000600001123456789018"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anUnknownCountryIsRejected() {
        assertThatThrownBy(() -> Iban.parse("XX7630006000011234567890189"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aGermanIbanOf22CharactersIsValid() {
        assertThat(Iban.parse("DE89370400440532013000").lastFour()).isEqualTo("3000");
    }

    @Test
    void textThatIsNotAnIbanIsRejected() {
        assertThatThrownBy(() -> Iban.parse("FR76-3000-6000")).isInstanceOf(IllegalArgumentException.class);
    }
}
