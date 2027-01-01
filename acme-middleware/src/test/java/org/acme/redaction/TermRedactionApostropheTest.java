package org.acme.redaction;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A term with an apostrophe matches both the straight and the curly apostrophe. A plain unit test.
 */
class TermRedactionApostropheTest {

    private final TermRedactionService redactor = new TermRedactionService(() -> List.of("mal à l'épaule"));

    @Test
    void ac1ACurlyApostropheInTheTextMatchesTheTerm() {
        assertThat(redactor.redact("Il a mal à l’épaule ce matin").text()).isEqualTo("Il a [redacted-1] ce matin");
    }

    @Test
    void ac2AStraightApostropheInTheTextStillMatchesTheTerm() {
        assertThat(redactor.redact("Il a mal à l'épaule ce matin").text()).isEqualTo("Il a [redacted-1] ce matin");
    }
}
