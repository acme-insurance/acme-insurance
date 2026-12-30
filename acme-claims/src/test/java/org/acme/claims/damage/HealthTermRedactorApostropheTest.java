package org.acme.claims.damage;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A term with an apostrophe matches both the straight and the curly apostrophe. A plain unit test.
 */
class HealthTermRedactorApostropheTest {

    private final HealthTermRedactor redactor = new HealthTermRedactor(() -> List.of("mal à l'épaule"));

    @Test
    void ac1ACurlyApostropheInTheTextMatchesTheTerm() {
        assertThat(redactor.redact("Il a mal à l’épaule ce matin")).isEqualTo("Il a [redacted] ce matin");
    }

    @Test
    void ac2AStraightApostropheInTheTextStillMatchesTheTerm() {
        assertThat(redactor.redact("Il a mal à l'épaule ce matin")).isEqualTo("Il a [redacted] ce matin");
    }
}
